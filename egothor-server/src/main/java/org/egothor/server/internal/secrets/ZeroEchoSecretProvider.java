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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;
import javax.crypto.SecretKey;
import zeroecho.core.storage.KeyringPassword;
import zeroecho.core.CryptoAlgorithms;
import zeroecho.core.alg.aes.AesKeyGenSpec;
import zeroecho.core.alg.aes.AesKeyImportSpec;
import zeroecho.core.alg.ed25519.Ed25519KeyGenSpec;
import zeroecho.core.alg.ed25519.Ed25519PrivateKeySpec;
import zeroecho.core.alg.ed25519.Ed25519PublicKeySpec;
import zeroecho.core.storage.KeyringStore;

/**
 * Production ZeroEcho-backed secret provider for T14 provider lifecycle operations.
 *
 * <p>The provider stores supported key material in a ZeroEcho {@link KeyringStore}. EGOTHOR catalog
 * and security-administration results receive only the non-secret {@code zeroecho:} reference and
 * bounded safe metadata. Raw key bytes are copied only while constructing ZeroEcho import
 * specifications or returning caller-owned {@link WipeableSecret} instances from
 * {@link #resolve(String, KeyReference)} and {@link #resolvePrivateKeyMaterial(String, KeyReference, String)}.</p>
 *
 * <p>Instances are thread-safe. The provider opens an existing password-protected keyring during
 * construction or creates a missing one on the first mutation. It holds the ZeroEcho filesystem
 * ownership lock until {@link #close()}. All access and
 * closure are serialized on the provider instance. ZeroEcho performs encrypted durable mutation,
 * atomic key-pair insertion, alias deletion, and nonce reservation. Callers must close the provider
 * before another process opens the same keyring.</p>
 */
public final class ZeroEchoSecretProvider implements SecretProvider, AutoCloseable {

    /** Environment variable containing the password for the encrypted server keyring. */
    public static final String KEYRING_PASSWORD_ENV = "EGOTHOR_ZEROECHO_KEYRING_PASSWORD";

    private static final String AES_ALGORITHM_ID = "AES";
    private static final String ED25519_ALGORITHM_ID = "Ed25519";
    private static final String STATE_ACTIVE = "ACTIVE";
    private static final int AES_128_BYTES = 16;
    private static final int AES_192_BYTES = 24;
    private static final int AES_256_BYTES = 32;
    private static final int ED25519_KEY_SIZE_BITS = 256;
    private static final byte[] ED25519_PAIR_PROBE =
            "egothor-zeroecho-ed25519-pair-proof".getBytes(StandardCharsets.UTF_8);

    private final ReentrantLock lifecycleLock = new ReentrantLock();
    private final Path keyringPath;
    private final KeyringPassword keyringPassword;
    private KeyringStore store;
    private boolean closed;

    /**
     * Creates a ZeroEcho-backed provider bound to one provider-owned keyring file.
     *
     * @param keyringPath provider-owned ZeroEcho keyring path
     * @throws IllegalStateException if the environment password is unavailable
     */
    public ZeroEchoSecretProvider(final Path keyringPath) {
        this(keyringPath, System::getenv);
    }

    /**
     * Creates a provider using a password obtained from the supplied environment reader.
     * The password must be present before the provider is constructed. The reader is not retained.
     *
     * @param keyringPath provider-owned encrypted keyring path
     * @param environment source of the keyring password
     * @throws IllegalStateException if the password is absent or empty
     */
    public ZeroEchoSecretProvider(
            final Path keyringPath,
            final EnvironmentSecretProvider.EnvironmentReader environment) {
        this(keyringPath, passwordFromEnvironment(environment));
    }

    /**
     * Creates a provider with caller-supplied password characters for deterministic tests and
     * explicitly controlled tools. The array remains owned by the caller and is defensively copied.
     *
     * @param keyringPath provider-owned encrypted keyring path
     * @param password caller-owned password characters
     */
    public ZeroEchoSecretProvider(final Path keyringPath, final char[] password) {
        this(keyringPath, new KeyringPassword(password));
    }

    private ZeroEchoSecretProvider(final Path keyringPath, final KeyringPassword password) {
        this.keyringPath = Objects.requireNonNull(keyringPath, "keyringPath")
                .toAbsolutePath()
                .normalize();
        this.keyringPassword = password;
        if (Files.exists(this.keyringPath)) {
            try {
                store = KeyringStore.open(this.keyringPath, keyringPassword);
            } catch (final IOException | GeneralSecurityException exception) {
                keyringPassword.close();
                throw new IllegalStateException("ZeroEcho keyring could not be opened.", exception);
            }
        }
    }

    private static KeyringPassword passwordFromEnvironment(
            final EnvironmentSecretProvider.EnvironmentReader environment) {
        final String value = Objects.requireNonNull(environment, "environment")
                .getenv(KEYRING_PASSWORD_ENV);
        if (value == null || value.isEmpty()) {
            throw new IllegalStateException("ZeroEcho keyring password is unavailable.");
        }
        final char[] characters = value.toCharArray();
        try {
            return new KeyringPassword(characters);
        } finally {
            Arrays.fill(characters, '\0');
        }
    }

    @Override
    public KeyReferenceKind kind() {
        return KeyReferenceKind.ZEROECHO;
    }

    @Override
    public SecretLifecycleCapabilities lifecycleCapabilities() {
        return new SecretLifecycleCapabilities(kind(), true, true, false, true, true);
    }

    @Override
    public KeyAvailability resolve(final String keyReferenceId, final KeyReference reference) {
        lifecycleLock.lock();
        try {
            final String id = requireSafeProviderKeyAlias(keyReferenceId);
            if (reference.kind() != kind()) {
                return KeyAvailability.unavailable(
                        id,
                        reference,
                        KeyAvailabilityStatus.INVALID_REFERENCE,
                        KeyAvailabilityDiagnostic.PROVIDER_KIND_MISMATCH);
            }
            try {
                final KeyringStore store = loadStoreIfPresent();
                if (store == null || !store.contains(reference.payload())) {
                    return unavailable(id, reference);
                }
                final SecretKey secretKey = store.getSecret(reference.payload());
                final byte[] encoded = secretKey.getEncoded();
                if (encoded == null || encoded.length == 0) {
                    return unavailable(id, reference);
                }
                try {
                    return KeyAvailability.available(id, reference, WipeableSecret.copyOf(encoded));
                } finally {
                    Arrays.fill(encoded, (byte) 0);
                }
            } catch (final IOException | GeneralSecurityException | IllegalArgumentException exception) {
                return unavailable(id, reference);
            }
        } finally {
            lifecycleLock.unlock();
        }
    }

    @Override
    public SecretLifecycleResult generate(final String keyReferenceId, final String algorithmId) {
        lifecycleLock.lock();
        try {
            final String id = requireSafeProviderKeyAlias(keyReferenceId);
            if (ed25519GenerationRequested(algorithmId)) {
                return generateEd25519KeyPairLocked(id);
            }
            final AesKeyGenSpec spec;
            try {
                spec = generationSpec(algorithmId);
            } catch (final IllegalArgumentException exception) {
                return unsupported(id, SecretLifecycleDiagnostic.GENERATE_UNSUPPORTED);
            }
            final byte[] encoded;
            try {
                final SecretKey generated = CryptoAlgorithms.require(AES_ALGORITHM_ID)
                        .symmetricKeyGenerator(AesKeyGenSpec.class).generateSecret(spec);
                encoded = generated.getEncoded();
            } catch (final GeneralSecurityException | IllegalArgumentException exception) {
                return failed(id);
            }
            if (encoded == null || encoded.length == 0) {
                return failed(id);
            }
            try {
                persistSecret(id, AES_ALGORITHM_ID, AesKeyImportSpec.fromRaw(encoded));
                return SecretLifecycleResult.success(id, reference(id), metadata(AES_ALGORITHM_ID, spec.keySizeBits()));
            } catch (final IOException | GeneralSecurityException | IllegalArgumentException exception) {
                return failed(id);
            } finally {
                Arrays.fill(encoded, (byte) 0);
            }
        } finally {
            lifecycleLock.unlock();
        }
    }

    @Override
    public SecretLifecycleResult importSecret(
            final String keyReferenceId,
            final String algorithmId,
            final WipeableSecret secret) {
        lifecycleLock.lock();
        try {
            final String id = requireSafeProviderKeyAlias(keyReferenceId);
            Objects.requireNonNull(secret, "secret");
            final byte[] imported;
            try {
                imported = secret.copyBytes();
            } catch (final SecretProviderException exception) {
                return failed(id);
            }
            try {
                validateImportAlgorithm(algorithmId, imported.length);
                persistSecret(id, AES_ALGORITHM_ID, AesKeyImportSpec.fromRaw(imported));
                return SecretLifecycleResult.success(
                        id,
                        reference(id),
                        metadata(AES_ALGORITHM_ID, imported.length * Byte.SIZE));
            } catch (final IOException | GeneralSecurityException | IllegalArgumentException exception) {
                return failed(id);
            } finally {
                Arrays.fill(imported, (byte) 0);
            }
        } finally {
            lifecycleLock.unlock();
        }
    }

    /**
     * Generates a provider-owned Ed25519 key pair in the ZeroEcho keyring.
     *
     * <p>The private key is stored as a ZeroEcho private-key record and the public key as a
     * ZeroEcho public-key record under the same alias. The returned lifecycle result contains only
     * safe metadata and a redacted {@code zeroecho:} reference. Callers must use
     * {@link #resolvePrivateKeyMaterial(String, KeyReference, String)} only inside signing-side
     * authority code and must publish only the public material returned by
     * {@link #resolvePublicKeyMaterial(String, KeyReference, String)}.</p>
     *
     * @param keyReferenceId non-secret key alias
     * @return lifecycle result with safe metadata
     */
    public SecretLifecycleResult generateEd25519KeyPair(final String keyReferenceId) {
        lifecycleLock.lock();
        try {
            final String id = requireSafeProviderKeyAlias(keyReferenceId);
            return generateEd25519KeyPairLocked(id);
        } finally {
            lifecycleLock.unlock();
        }
    }

    /**
     * Imports an externally supplied Ed25519 key pair into provider-owned ZeroEcho storage.
     *
     * @param keyReferenceId non-secret key alias
     * @param privatePkcs8 temporary PKCS#8 private-key material
     * @param publicX509 X.509 SubjectPublicKeyInfo public-key material
     * @return lifecycle result with safe metadata
     */
    public SecretLifecycleResult importEd25519KeyPair(
            final String keyReferenceId,
            final WipeableSecret privatePkcs8,
            final byte[] publicX509) {
        lifecycleLock.lock();
        try {
            final String id = requireSafeProviderKeyAlias(keyReferenceId);
            final KeyringStore store;
            try {
                store = storeForMutation();
            } catch (final IOException | GeneralSecurityException exception) {
                return failed(id);
            }
            if (store.contains(id)) {
                return failed(id);
            }
            Objects.requireNonNull(privatePkcs8, "privatePkcs8");
            final byte[] privateEncoded;
            try {
                privateEncoded = privatePkcs8.copyBytes();
            } catch (final SecretProviderException exception) {
                return failed(id);
            }
            final byte[] publicEncoded = Objects.requireNonNull(publicX509, "publicX509").clone();
            try {
                validateEd25519Pair(privateEncoded, publicEncoded);
                persistEd25519KeyPair(store, id, privateEncoded, publicEncoded);
                return SecretLifecycleResult.success(
                        id,
                        reference(id),
                        metadata(ED25519_ALGORITHM_ID, ED25519_KEY_SIZE_BITS));
            } catch (final IOException | GeneralSecurityException | IllegalArgumentException exception) {
                return failed(id);
            } finally {
                wipe(privateEncoded);
                wipe(publicEncoded);
            }
        } finally {
            lifecycleLock.unlock();
        }
    }

    /**
     * Resolves encoded private key material from a ZeroEcho private-key entry.
     *
     * @param keyReferenceId non-secret key alias
     * @param reference expected ZeroEcho reference
     * @param expectedAlgorithmId expected algorithm identifier
     * @return availability result containing caller-owned encoded private material when available
     */
    public KeyAvailability resolvePrivateKeyMaterial(
            final String keyReferenceId,
            final KeyReference reference,
            final String expectedAlgorithmId) {
        lifecycleLock.lock();
        try {
            final String id = SecretValidation.requireBoundedText(keyReferenceId, "keyReferenceId", 64);
            final String expected = SecretValidation.requireBoundedText(
                    expectedAlgorithmId,
                    "expectedAlgorithmId",
                    64);
            if (reference.kind() != kind()) {
                return KeyAvailability.unavailable(
                        id,
                        reference,
                        KeyAvailabilityStatus.INVALID_REFERENCE,
                        KeyAvailabilityDiagnostic.PROVIDER_KIND_MISMATCH);
            }
            try {
                final KeyringStore store = loadStoreIfPresent();
                if (store == null || !store.contains(reference.payload())) {
                    return unavailable(id, reference);
                }
                final KeyringStore.PrivateWithId stored = store.getPrivateWithId(reference.payload());
                if (!expected.equals(stored.algorithm())) {
                    return KeyAvailability.unavailable(
                            id,
                            reference,
                            KeyAvailabilityStatus.INCORRECT,
                            KeyAvailabilityDiagnostic.VERIFICATION_FAILED);
                }
                final byte[] encoded = stored.key().getEncoded();
                if (encoded == null || encoded.length == 0) {
                    return unavailable(id, reference);
                }
                try {
                    return KeyAvailability.available(id, reference, WipeableSecret.copyOf(encoded));
                } finally {
                    wipe(encoded);
                }
            } catch (final IOException | GeneralSecurityException | IllegalArgumentException exception) {
                return unavailable(id, reference);
            }
        } finally {
            lifecycleLock.unlock();
        }
    }

    /**
     * Resolves encoded public key material from a ZeroEcho public-key entry.
     *
     * @param keyReferenceId non-secret key alias
     * @param reference expected ZeroEcho reference
     * @param expectedAlgorithmId expected algorithm identifier
     * @return caller-owned encoded public material
     * @throws SecretProviderException if the reference is unavailable, mismatched, or invalid
     */
    public byte[] resolvePublicKeyMaterial(
            final String keyReferenceId,
            final KeyReference reference,
            final String expectedAlgorithmId) {
        lifecycleLock.lock();
        try {
            SecretValidation.requireBoundedText(keyReferenceId, "keyReferenceId", 64);
            final String expected = SecretValidation.requireBoundedText(
                    expectedAlgorithmId,
                    "expectedAlgorithmId",
                    64);
            if (reference.kind() != kind()) {
                throw new SecretProviderException("Public key reference provider kind is invalid.");
            }
            try {
                final KeyringStore store = loadStoreIfPresent();
                if (store == null || !store.contains(reference.payload())) {
                    throw new SecretProviderException("Public key material is unavailable.");
                }
                final KeyringStore.PublicWithId stored = store.getPublicWithId(reference.payload());
                if (!expected.equals(stored.algorithm())) {
                    throw new SecretProviderException("Public key material uses an unexpected algorithm.");
                }
                final byte[] encoded = stored.key().getEncoded();
                if (encoded == null || encoded.length == 0) {
                    throw new SecretProviderException("Public key material is unavailable.");
                }
                return encoded.clone();
            } catch (final IOException | GeneralSecurityException | IllegalArgumentException exception) {
                throw new SecretProviderException("Public key material could not be resolved.", exception);
            }
        } finally {
            lifecycleLock.unlock();
        }
    }

    @Override
    public SecretLifecycleResult disable(final String keyReferenceId, final KeyReference reference) {
        final String id = SecretValidation.requireBoundedText(keyReferenceId, "keyReferenceId", 64);
        return SecretLifecycleResult.unsupported(id, reference, SecretLifecycleDiagnostic.DISABLE_UNSUPPORTED);
    }

    @Override
    public SecretLifecycleResult delete(final String keyReferenceId, final KeyReference reference) {
        lifecycleLock.lock();
        try {
            final String id = SecretValidation.requireBoundedText(keyReferenceId, "keyReferenceId", 64);
            if (reference.kind() != kind()) {
                return SecretLifecycleResult.failed(id, reference, SecretLifecycleDiagnostic.INVALID_REFERENCE);
            }
            try {
                final KeyringStore existing = loadStoreIfPresent();
                if (existing == null || !existing.contains(reference.payload())) {
                    return SecretLifecycleResult.failed(id, reference, SecretLifecycleDiagnostic.PROVIDER_REJECTED);
                }
                if (!existing.removeAlias(reference.payload())) {
                    return SecretLifecycleResult.failed(id, reference, SecretLifecycleDiagnostic.PROVIDER_REJECTED);
                }
                return SecretLifecycleResult.success(id, reference, lifecycleMetadata("unknown", "DELETED"));
            } catch (final IOException | GeneralSecurityException | IllegalArgumentException exception) {
                return SecretLifecycleResult.failed(id, reference, SecretLifecycleDiagnostic.PROVIDER_REJECTED);
            }
        } finally {
            lifecycleLock.unlock();
        }
    }

    @Override
    public SecretLifecycleResult describe(final String keyReferenceId, final KeyReference reference) {
        lifecycleLock.lock();
        try {
            final String id = SecretValidation.requireBoundedText(keyReferenceId, "keyReferenceId", 64);
            if (reference.kind() != kind()) {
                return SecretLifecycleResult.failed(id, reference, SecretLifecycleDiagnostic.INVALID_REFERENCE);
            }
            try {
                final KeyringStore store = loadStoreIfPresent();
                if (store == null || !store.contains(reference.payload())) {
                    return SecretLifecycleResult.failed(id, reference, SecretLifecycleDiagnostic.PROVIDER_REJECTED);
                }
                final KeyringStore.SecretWithId stored = store.getSecretWithId(reference.payload());
                final SecretKey secretKey = stored.key();
                final byte[] encoded = secretKey.getEncoded();
                final int keySizeBits = encoded == null ? 0 : encoded.length * Byte.SIZE;
                if (encoded != null) {
                    Arrays.fill(encoded, (byte) 0);
                }
                return SecretLifecycleResult.success(id, reference, metadata(stored.algorithm(), keySizeBits));
            } catch (final IOException | GeneralSecurityException | IllegalArgumentException exception) {
                return SecretLifecycleResult.failed(id, reference, SecretLifecycleDiagnostic.PROVIDER_REJECTED);
            }
        } finally {
            lifecycleLock.unlock();
        }
    }

    /**
     * Returns safe algorithm identifiers discovered by ZeroEcho.
     *
     * @return immutable algorithm-id list
     */
    public List<String> availableAlgorithmIds() {
        final ArrayList<String> algorithms = new ArrayList<>(CryptoAlgorithms.available());
        algorithms.sort(String::compareTo);
        return List.copyOf(algorithms);
    }

    /**
     * Validates a provider-owned non-secret key alias that is safe for ZeroEcho keyring use and for
     * later JWS {@code kid} emission.
     *
     * <p>The accepted grammar is a bounded sequence of ASCII letters, digits, hyphen, underscore, and
     * dot characters. Dots may separate non-empty segments, but the alias must not start or end with a
     * dot, contain empty dot segments, consist only of punctuation, contain whitespace or path
     * separators, or rely on trimming. The returned value is the original validated alias.</p>
     *
     * @param keyReferenceId candidate provider alias
     * @return validated alias
     * @throws SecretProviderException if the alias is blank, overlong, path-like, or otherwise unsafe
     */
    public static String requireSafeProviderKeyAlias(final String keyReferenceId) {
        Objects.requireNonNull(keyReferenceId, "keyReferenceId");
        if (keyReferenceId.isEmpty() || keyReferenceId.length() > 64) {
            throw new SecretProviderException("Provider key alias is invalid.");
        }
        if (!keyReferenceId.equals(keyReferenceId.trim())) {
            throw new SecretProviderException("Provider key alias is invalid.");
        }
        boolean hasAlphaNumeric = false;
        boolean previousDot = false;
        for (int index = 0; index < keyReferenceId.length(); index++) {
            final char valueChar = keyReferenceId.charAt(index);
            final boolean alphaNumeric = valueChar >= 'A' && valueChar <= 'Z'
                    || valueChar >= 'a' && valueChar <= 'z'
                    || valueChar >= '0' && valueChar <= '9';
            final boolean punctuation = valueChar == '-' || valueChar == '_' || valueChar == '.';
            if (!alphaNumeric && !punctuation) {
                throw new SecretProviderException("Provider key alias is invalid.");
            }
            if (Character.isWhitespace(valueChar) || Character.isISOControl(valueChar)) {
                throw new SecretProviderException("Provider key alias is invalid.");
            }
            if (valueChar == '.') {
                if (index == 0 || index == keyReferenceId.length() - 1 || previousDot) {
                    throw new SecretProviderException("Provider key alias is invalid.");
                }
                previousDot = true;
            } else {
                previousDot = false;
            }
            hasAlphaNumeric |= alphaNumeric;
        }
        if (!hasAlphaNumeric || keyReferenceId.endsWith(".pub") || keyReferenceId.endsWith(".priv")) {
            throw new SecretProviderException("Provider key alias is invalid.");
        }
        return keyReferenceId;
    }

    private void persistSecret(
            final String keyReferenceId,
            final String algorithmId,
            final AesKeyImportSpec importSpec) throws IOException, GeneralSecurityException {
        final SecretKey key = CryptoAlgorithms.require(algorithmId)
                .symmetricKeyImporter(AesKeyImportSpec.class).importSecret(importSpec);
        storeForMutation().putSecret(keyReferenceId, algorithmId, key);
    }

    private void persistEd25519KeyPair(
            final KeyringStore store,
            final String keyReferenceId,
            final byte[] privatePkcs8,
            final byte[] publicX509) throws IOException, GeneralSecurityException {
        final PrivateKey privateKey = CryptoAlgorithms.require(ED25519_ALGORITHM_ID)
                .privateKeyImporter(Ed25519PrivateKeySpec.class)
                .importPrivate(new Ed25519PrivateKeySpec(privatePkcs8));
        final PublicKey publicKey = CryptoAlgorithms.require(ED25519_ALGORITHM_ID)
                .publicKeyImporter(Ed25519PublicKeySpec.class)
                .importPublic(new Ed25519PublicKeySpec(publicX509));
        store.putKeyPairIfAbsent(keyReferenceId, ED25519_ALGORITHM_ID, new KeyPair(publicKey, privateKey));
    }

    private KeyringStore loadStoreIfPresent() throws IOException, GeneralSecurityException {
        if (closed) {
            throw new IllegalStateException("ZeroEcho provider is closed.");
        }
        if (store == null && Files.exists(keyringPath)) {
            store = KeyringStore.open(keyringPath, keyringPassword);
        }
        return store;
    }

    private KeyringStore storeForMutation() throws IOException, GeneralSecurityException {
        final KeyringStore existing = loadStoreIfPresent();
        if (existing != null) {
            return existing;
        }
        store = KeyringStore.create(keyringPath, keyringPassword);
        return store;
    }

    /**
     * Closes the provider-owned keyring and clears its copied password. Further operations fail.
     * Concurrent operations are serialized with closure.
     */
    @Override
    @SuppressWarnings("PMD.UseTryWithResources") // The provider owns the keyring across requests and closes it at lifecycle shutdown.
    public void close() {
        lifecycleLock.lock();
        try {
            if (!closed) {
                closed = true;
                try {
                    if (store != null) {
                        store.close();
                    }
                } finally {
                    keyringPassword.close();
                }
            }
        } finally {
            lifecycleLock.unlock();
        }
    }

    private static AesKeyGenSpec generationSpec(final String algorithmId) {
        final String normalized = normalizeAlgorithmId(algorithmId);
        return switch (normalized) {
            case "AES", "AES-256", "AES256" -> AesKeyGenSpec.aes256();
            case "AES-192", "AES192" -> AesKeyGenSpec.aes192();
            case "AES-128", "AES128" -> AesKeyGenSpec.aes128();
            default -> throw new IllegalArgumentException("Unsupported ZeroEcho generation algorithm.");
        };
    }

    private SecretLifecycleResult generateEd25519KeyPairLocked(final String id) {
        final KeyringStore store;
        try {
            store = storeForMutation();
        } catch (final IOException | GeneralSecurityException exception) {
            return failed(id);
        }
        if (store.contains(id)) {
            return failed(id);
        }
        final KeyPair generated;
        try {
            generated = CryptoAlgorithms.require(ED25519_ALGORITHM_ID)
                    .asymmetricKeyPairGenerator(Ed25519KeyGenSpec.class)
                    .generateKeyPair(Ed25519KeyGenSpec.defaultSpec());
        } catch (final GeneralSecurityException | IllegalArgumentException exception) {
            return failed(id);
        }
        final byte[] privateEncoded = generated.getPrivate().getEncoded();
        final byte[] publicEncoded = generated.getPublic().getEncoded();
        if (privateEncoded == null || privateEncoded.length == 0
                || publicEncoded == null || publicEncoded.length == 0) {
            wipe(privateEncoded);
            wipe(publicEncoded);
            return failed(id);
        }
        try {
            persistEd25519KeyPair(store, id, privateEncoded, publicEncoded);
            return SecretLifecycleResult.success(
                    id,
                    reference(id),
                    metadata(ED25519_ALGORITHM_ID, ED25519_KEY_SIZE_BITS));
        } catch (final IOException | GeneralSecurityException | IllegalArgumentException exception) {
            return failed(id);
        } finally {
            wipe(privateEncoded);
            wipe(publicEncoded);
        }
    }

    private static boolean ed25519GenerationRequested(final String algorithmId) {
        try {
            return "ED25519".equals(normalizeAlgorithmId(algorithmId));
        } catch (final IllegalArgumentException exception) {
            return false;
        }
    }

    private static void validateImportAlgorithm(final String algorithmId, final int lengthBytes) {
        final String normalized = normalizeAlgorithmId(algorithmId);
        if (lengthBytes != AES_128_BYTES && lengthBytes != AES_192_BYTES && lengthBytes != AES_256_BYTES) {
            throw new IllegalArgumentException("Unsupported ZeroEcho import key size.");
        }
        if ("AES".equals(normalized)) {
            return;
        }
        if (("AES-128".equals(normalized) || "AES128".equals(normalized)) && lengthBytes == AES_128_BYTES) {
            return;
        }
        if (("AES-192".equals(normalized) || "AES192".equals(normalized)) && lengthBytes == AES_192_BYTES) {
            return;
        }
        if (("AES-256".equals(normalized) || "AES256".equals(normalized)) && lengthBytes == AES_256_BYTES) {
            return;
        }
        throw new IllegalArgumentException("Unsupported ZeroEcho import algorithm.");
    }

    private static String normalizeAlgorithmId(final String algorithmId) {
        return SecretValidation.requireBoundedText(algorithmId, "algorithmId", 64).toUpperCase(Locale.ROOT);
    }

    private static KeyReference reference(final String keyReferenceId) {
        return KeyReference.parse(KeyReferenceKind.ZEROECHO.scheme() + ':' + keyReferenceId);
    }

    private static KeyAvailability unavailable(final String id, final KeyReference reference) {
        return KeyAvailability.unavailable(
                id,
                reference,
                KeyAvailabilityStatus.UNAVAILABLE,
                KeyAvailabilityDiagnostic.SECRET_UNAVAILABLE);
    }

    private static SecretLifecycleResult unsupported(
            final String id,
            final SecretLifecycleDiagnostic diagnostic) {
        return SecretLifecycleResult.unsupported(id, reference(id), diagnostic);
    }

    private static SecretLifecycleResult failed(final String id) {
        return SecretLifecycleResult.failed(id, reference(id), SecretLifecycleDiagnostic.PROVIDER_REJECTED);
    }

    private static Map<String, String> metadata(final String algorithmId, final int keySizeBits) {
        final LinkedHashMap<String, String> metadata = new LinkedHashMap<>();
        metadata.put("algorithmId", SecretValidation.requireBoundedText(algorithmId, "algorithmId", 64));
        metadata.put("keySizeBits", Integer.toString(keySizeBits));
        metadata.put("providerState", STATE_ACTIVE);
        return Map.copyOf(metadata);
    }

    private static Map<String, String> lifecycleMetadata(final String algorithmId, final String state) {
        final LinkedHashMap<String, String> metadata = new LinkedHashMap<>();
        metadata.put("algorithmId", SecretValidation.requireBoundedText(algorithmId, "algorithmId", 64));
        metadata.put("providerState", SecretValidation.requireBoundedText(state, "providerState", 32));
        return Map.copyOf(metadata);
    }

    private static void validateEd25519Pair(final byte[] privatePkcs8, final byte[] publicX509)
            throws GeneralSecurityException {
        final PrivateKey privateKey = CryptoAlgorithms.require(ED25519_ALGORITHM_ID)
                .privateKeyImporter(Ed25519PrivateKeySpec.class)
                .importPrivate(new Ed25519PrivateKeySpec(privatePkcs8));
        final PublicKey publicKey = CryptoAlgorithms.require(ED25519_ALGORITHM_ID)
                .publicKeyImporter(Ed25519PublicKeySpec.class)
                .importPublic(new Ed25519PublicKeySpec(publicX509));
        final Signature signer = Signature.getInstance(ED25519_ALGORITHM_ID);
        signer.initSign(privateKey);
        signer.update(ED25519_PAIR_PROBE);
        final byte[] signature = signer.sign();
        try {
            final Signature verifier = Signature.getInstance(ED25519_ALGORITHM_ID);
            verifier.initVerify(publicKey);
            verifier.update(ED25519_PAIR_PROBE);
            if (!verifier.verify(signature)) {
                throw new GeneralSecurityException("Ed25519 key pair proof failed.");
            }
        } finally {
            wipe(signature);
        }
    }

    private static void wipe(final byte[] material) {
        if (material != null) {
            Arrays.fill(material, (byte) 0);
        }
    }
}

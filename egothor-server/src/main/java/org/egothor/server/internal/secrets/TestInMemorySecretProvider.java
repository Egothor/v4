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

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Deterministic test-only in-memory provider.
 */
public final class TestInMemorySecretProvider implements SecretProvider {

    private final Map<String, StoredSecret> secretsById;
    private final ReentrantLock lock;

    /**
     * Creates a provider from caller-owned secret byte arrays.
     *
     * @param secretsById map from memory reference id to secret bytes
     */
    public TestInMemorySecretProvider(final Map<String, byte[]> secretsById) {
        Objects.requireNonNull(secretsById, "secretsById");
        final HashMap<String, StoredSecret> copy = new HashMap<>(secretsById.size());
        for (final Map.Entry<String, byte[]> entry : secretsById.entrySet()) {
            final String id = SecretValidation.requireBoundedText(entry.getKey(), "memory key id", 128);
            final byte[] value = Objects.requireNonNull(entry.getValue(), "memory secret").clone();
            if (value.length == 0) {
                throw new SecretProviderException("Test in-memory secret must not be empty.");
            }
            copy.put(id, activeSecret(value));
        }
        this.secretsById = copy;
        this.lock = new ReentrantLock();
    }

    @Override
    public KeyReferenceKind kind() {
        return KeyReferenceKind.TEST_IN_MEMORY;
    }

    @Override
    public KeyAvailability resolve(final String keyReferenceId, final KeyReference reference) {
        if (reference.kind() != kind()) {
            return KeyAvailability.unavailable(
                    keyReferenceId,
                    reference,
                    KeyAvailabilityStatus.INVALID_REFERENCE,
                    KeyAvailabilityDiagnostic.PROVIDER_KIND_MISMATCH);
        }
        final StoredSecret stored;
        lock.lock();
        try {
            stored = secretsById.get(reference.payload());
        } finally {
            lock.unlock();
        }
        if (stored == null || stored.state() != ProviderSecretState.ACTIVE) {
            return KeyAvailability.unavailable(
                    keyReferenceId,
                    reference,
                    KeyAvailabilityStatus.UNAVAILABLE,
                    KeyAvailabilityDiagnostic.SECRET_UNAVAILABLE);
        }
        final byte[] copy = stored.secret().clone();
        try {
            return KeyAvailability.available(keyReferenceId, reference, WipeableSecret.copyOf(copy));
        } finally {
            Arrays.fill(copy, (byte) 0);
        }
    }

    @Override
    public SecretLifecycleCapabilities lifecycleCapabilities() {
        return new SecretLifecycleCapabilities(kind(), true, true, true, true, true);
    }

    @Override
    public SecretLifecycleResult generate(final String keyReferenceId, final String algorithmId) {
        final String id = SecretValidation.requireBoundedText(keyReferenceId, "keyReferenceId", 64);
        final String algorithm = SecretValidation.requireBoundedText(algorithmId, "algorithmId", 64);
        final KeyReference reference = KeyReference.parse(kind().scheme() + ':' + id);
        final byte[] generated = ("test-provider:" + id + ':' + algorithm).getBytes(StandardCharsets.UTF_8);
        try {
            lock.lock();
            try {
                replaceSecret(id, generated.clone(), ProviderSecretState.ACTIVE);
            } finally {
                lock.unlock();
            }
            return SecretLifecycleResult.success(id, reference, metadata(algorithm, ProviderSecretState.ACTIVE));
        } finally {
            Arrays.fill(generated, (byte) 0);
        }
    }

    @Override
    public SecretLifecycleResult importSecret(
            final String keyReferenceId,
            final String algorithmId,
            final WipeableSecret secret) {
        final String id = SecretValidation.requireBoundedText(keyReferenceId, "keyReferenceId", 64);
        final String algorithm = SecretValidation.requireBoundedText(algorithmId, "algorithmId", 64);
        final KeyReference reference = KeyReference.parse(kind().scheme() + ':' + id);
        final byte[] copy = Objects.requireNonNull(secret, "secret").copyBytes();
        try {
            lock.lock();
            try {
                replaceSecret(id, copy.clone(), ProviderSecretState.ACTIVE);
            } finally {
                lock.unlock();
            }
            return SecretLifecycleResult.success(id, reference, metadata(algorithm, ProviderSecretState.ACTIVE));
        } finally {
            Arrays.fill(copy, (byte) 0);
        }
    }

    @Override
    public SecretLifecycleResult disable(final String keyReferenceId, final KeyReference reference) {
        final String id = SecretValidation.requireBoundedText(keyReferenceId, "keyReferenceId", 64);
        if (reference.kind() != kind()) {
            return SecretLifecycleResult.failed(id, reference, SecretLifecycleDiagnostic.INVALID_REFERENCE);
        }
        lock.lock();
        try {
            final StoredSecret stored = secretsById.get(reference.payload());
            if (stored == null) {
                return SecretLifecycleResult.failed(id, reference, SecretLifecycleDiagnostic.PROVIDER_REJECTED);
            }
            secretsById.put(reference.payload(), new StoredSecret(stored.secret(), ProviderSecretState.DISABLED));
        } finally {
            lock.unlock();
        }
        return SecretLifecycleResult.success(id, reference, metadata("unknown", ProviderSecretState.DISABLED));
    }

    @Override
    public SecretLifecycleResult delete(final String keyReferenceId, final KeyReference reference) {
        final String id = SecretValidation.requireBoundedText(keyReferenceId, "keyReferenceId", 64);
        if (reference.kind() != kind()) {
            return SecretLifecycleResult.failed(id, reference, SecretLifecycleDiagnostic.INVALID_REFERENCE);
        }
        final StoredSecret removed;
        lock.lock();
        try {
            removed = secretsById.remove(reference.payload());
        } finally {
            lock.unlock();
        }
        if (removed == null) {
            return SecretLifecycleResult.failed(id, reference, SecretLifecycleDiagnostic.PROVIDER_REJECTED);
        }
        removed.destroy();
        return SecretLifecycleResult.success(id, reference, metadata("unknown", ProviderSecretState.DELETED));
    }

    @Override
    public SecretLifecycleResult describe(final String keyReferenceId, final KeyReference reference) {
        return lifecyclePresent(keyReferenceId, reference);
    }

    private SecretLifecycleResult lifecyclePresent(
            final String keyReferenceId,
            final KeyReference reference) {
        final String id = SecretValidation.requireBoundedText(keyReferenceId, "keyReferenceId", 64);
        if (reference.kind() != kind()) {
            return SecretLifecycleResult.failed(id, reference, SecretLifecycleDiagnostic.INVALID_REFERENCE);
        }
        final ProviderSecretState state;
        lock.lock();
        try {
            final StoredSecret stored = secretsById.get(reference.payload());
            if (stored == null) {
                return SecretLifecycleResult.failed(id, reference, SecretLifecycleDiagnostic.PROVIDER_REJECTED);
            }
            state = stored.state();
        } finally {
            lock.unlock();
        }
        return SecretLifecycleResult.success(id, reference, metadata("unknown", state));
    }

    private void replaceSecret(
            final String id,
            final byte[] secret,
            final ProviderSecretState state) {
        final StoredSecret previous = secretsById.put(id, new StoredSecret(secret, state));
        if (previous != null) {
            previous.destroy();
        }
    }

    private static Map<String, String> metadata(final String algorithmId, final ProviderSecretState state) {
        final LinkedHashMap<String, String> metadata = new LinkedHashMap<>();
        metadata.put("algorithmId", SecretValidation.requireBoundedText(algorithmId, "algorithmId", 64));
        metadata.put("providerState", state.name());
        return Map.copyOf(metadata);
    }

    private static StoredSecret activeSecret(final byte[] secret) {
        return new StoredSecret(secret, ProviderSecretState.ACTIVE);
    }

    private enum ProviderSecretState {
        ACTIVE,
        DISABLED,
        DELETED
    }

    private record StoredSecret(byte[] secret, ProviderSecretState state) {

        private StoredSecret {
            secret = Objects.requireNonNull(secret, "secret");
            state = Objects.requireNonNull(state, "state");
        }

        private void destroy() {
            Arrays.fill(secret, (byte) 0);
        }
    }
}

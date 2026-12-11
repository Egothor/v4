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

import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Deterministic internal provider registry.
 *
 * <p>T5 intentionally avoids {@code ServiceLoader}, classpath scanning, reflection, and public
 * plugin SPI contracts. Providers are registered explicitly by kind.</p>
 */
public final class SecretProviderRegistry implements AutoCloseable {

    private final EnumMap<KeyReferenceKind, SecretProvider> providers;

    /**
     * Creates an empty registry.
     */
    public SecretProviderRegistry() {
        this.providers = new EnumMap<>(KeyReferenceKind.class);
    }

    /**
     * Creates the default T5 provider registry.
     *
     * @return default registry
     */
    public static SecretProviderRegistry defaults() {
        return defaults(System::getenv);
    }

    /**
     * Creates a default T5 provider registry with testable environment access.
     *
     * @param environment environment reader
     * @return default registry
     */
    public static SecretProviderRegistry defaults(final EnvironmentSecretProvider.EnvironmentReader environment) {
        final SecretProviderRegistry registry = new SecretProviderRegistry();
        registry.register(new EnvironmentSecretProvider(environment));
        registry.register(new LocalFileSecretProvider());
        registry.register(new UnavailableSecretProvider());
        registry.register(new UnsupportedSecretProvider(KeyReferenceKind.KMS));
        registry.register(new UnsupportedSecretProvider(KeyReferenceKind.ZEROECHO));
        return registry;
    }

    /**
     * Creates a default provider registry with a production ZeroEcho provider explicitly enabled.
     *
     * @param environment environment reader
     * @param zeroEchoKeyringPath provider-owned ZeroEcho keyring path
     * @return default registry with ZeroEcho lifecycle support
     */
    public static SecretProviderRegistry defaults(
            final EnvironmentSecretProvider.EnvironmentReader environment,
            final Path zeroEchoKeyringPath) {
        final SecretProviderRegistry registry = new SecretProviderRegistry();
        registry.register(new EnvironmentSecretProvider(environment));
        registry.register(new LocalFileSecretProvider());
        registry.register(new UnavailableSecretProvider());
        registry.register(new UnsupportedSecretProvider(KeyReferenceKind.KMS));
        registry.register(new ZeroEchoSecretProvider(
                Objects.requireNonNull(zeroEchoKeyringPath, "zeroEchoKeyringPath"), environment));
        return registry;
    }

    /**
     * Creates a registry for deterministic tests and explicit development-only use.
     *
     * @param environment environment reader
     * @param testSecrets test-only memory secrets
     * @return registry with the test-in-memory provider explicitly enabled
     */
    public static SecretProviderRegistry testDefaults(
        final EnvironmentSecretProvider.EnvironmentReader environment,
        final Map<String, byte[]> testSecrets) {
        final SecretProviderRegistry registry = defaults(environment);
        registry.register(new TestInMemorySecretProvider(Objects.requireNonNull(testSecrets, "testSecrets")));
        return registry;
    }

    /**
     * Registers a provider for its kind.
     *
     * @param provider provider implementation
     * @throws SecretProviderException if that kind is already registered
     */
    public void register(final SecretProvider provider) {
        final SecretProvider value = Objects.requireNonNull(provider, "provider");
        if (providers.putIfAbsent(value.kind(), value) != null) {
            throw new SecretProviderException("Duplicate secret provider registration is not allowed.");
        }
    }

    /**
     * Closes the registered ZeroEcho keyring provider, if present. Repeated closure is safe.
     */
    @Override
    public void close() {
        final SecretProvider provider = providers.get(KeyReferenceKind.ZEROECHO);
        if (provider instanceof ZeroEchoSecretProvider zeroEcho) {
            zeroEcho.close();
        }
    }

    /**
     * Resolves a provider by kind.
     *
     * @param kind provider kind
     * @return provider implementation
     * @throws SecretProviderException if the provider kind is not registered
     */
    public SecretProvider provider(final KeyReferenceKind kind) {
        final SecretProvider provider = providers.get(Objects.requireNonNull(kind, "kind"));
        if (provider == null) {
            throw new SecretProviderException("Secret provider kind is unsupported.");
        }
        return provider;
    }
}

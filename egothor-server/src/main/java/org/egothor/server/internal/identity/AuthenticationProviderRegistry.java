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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.egothor.server.configuration.EgothorServerRuntimeMode;

/**
 * Explicit authentication provider registry.
 */
final class AuthenticationProviderRegistry {

    private final Map<String, AuthenticationProvider> providers;

    private AuthenticationProviderRegistry(final Map<String, AuthenticationProvider> providers) {
        this.providers = Map.copyOf(providers);
    }

    static AuthenticationProviderRegistry of(
            final List<AuthenticationProvider> providers,
            final EgothorServerRuntimeMode runtimeMode) {
        Objects.requireNonNull(providers, "providers");
        Objects.requireNonNull(runtimeMode, "runtimeMode");
        final LinkedHashMap<String, AuthenticationProvider> byId = new LinkedHashMap<>();
        for (final AuthenticationProvider provider : providers) {
            final AuthenticationProviderDescriptor descriptor = provider.descriptor();
            if (byId.putIfAbsent(descriptor.providerId(), provider) != null) {
                throw new IdentityRepositoryFormatException("Authentication provider id is duplicated.");
            }
            if (runtimeMode == EgothorServerRuntimeMode.PRODUCTION) {
                if (descriptor.developmentOnly()) {
                    throw new IdentityRepositoryFormatException(
                            "Production runtime rejects enabled development-only authentication providers.");
                }
                if (descriptor.descriptorFingerprint().isEmpty()
                        || descriptor.implementationFingerprint().isEmpty()) {
                    throw new IdentityRepositoryFormatException(
                            "Production runtime rejects authentication providers without fingerprints.");
                }
            }
        }
        return new AuthenticationProviderRegistry(byId);
    }

    AuthenticationProvider provider(final String providerId) {
        final String id = IdentityValidation.validateMachineId(providerId, "providerId");
        return providers.get(id);
    }

    AuthenticationProviderInventory inventory() {
        final ArrayList<ProviderInventoryEntry> entries = new ArrayList<>(providers.size());
        for (final AuthenticationProvider provider : providers.values()) {
            entries.add(provider.descriptor().inventoryEntry(ProviderInventoryStatus.ENABLED));
        }
        return new AuthenticationProviderInventory(entries);
    }
}

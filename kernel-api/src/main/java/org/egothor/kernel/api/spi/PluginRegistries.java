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

package org.egothor.kernel.api.spi;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.egothor.kernel.api.exception.PluginResolutionException;

/**
 * Factory methods for immutable plugin registries.
 *
 * <p>The returned registries validate duplicate plugin identifiers eagerly. Plugin ids are unique
 * across the registry, not merely within one component type, so persisted references are
 * unambiguous.
 */
public final class PluginRegistries {

    private PluginRegistries() {
        throw new AssertionError("PluginRegistries must not be instantiated.");
    }

    /**
     * Creates an immutable registry from providers in deterministic order.
     *
     * @param providers provider list
     * @return immutable registry
     * @throws NullPointerException if {@code providers} or any provider is {@code null}
     * @throws PluginResolutionException if duplicate plugin ids are present or provider metadata is inconsistent
     */
    public static PluginRegistry of(final List<? extends PluginProvider<?>> providers) {
        return new ImmutablePluginRegistry(providers);
    }

    /**
     * Returns an empty immutable registry.
     *
     * @return empty registry
     */
    public static PluginRegistry empty() {
        return new ImmutablePluginRegistry(List.of());
    }

    private static final class ImmutablePluginRegistry implements PluginRegistry {
        private final List<PluginProvider<?>> providers;
        private final List<PluginDescriptor> descriptors;
        private final Map<String, PluginProvider<?>> providersByPluginId;

        private ImmutablePluginRegistry(final List<? extends PluginProvider<?>> inputProviders) {
            Objects.requireNonNull(inputProviders, "providers");
            ArrayList<PluginProvider<?>> copiedProviders = new ArrayList<>(inputProviders.size());
            ArrayList<PluginDescriptor> copiedDescriptors = new ArrayList<>(inputProviders.size());
            HashMap<String, PluginProvider<?>> mappedProviders = new HashMap<>(Math.max(16, inputProviders.size() * 2));
            for (int index = 0; index < inputProviders.size(); index++) {
                PluginProvider<?> provider = Objects.requireNonNull(inputProviders.get(index), "providers[" + index + "]");
                PluginDescriptor descriptor = Objects.requireNonNull(provider.descriptor(), "provider descriptor");
                Class<?> componentInterface = Objects.requireNonNull(provider.componentInterface(), "provider componentInterface");
                if (!componentInterface.isInterface()) {
                    throw new PluginResolutionException("Plugin provider componentInterface must be an interface: "
                            + componentInterface.getName());
                }
                PluginProvider<?> previous = mappedProviders.putIfAbsent(descriptor.pluginId(), provider);
                if (previous != null) {
                    throw new PluginResolutionException("Duplicate plugin id in registry: " + descriptor.pluginId());
                }
                copiedProviders.add(provider);
                copiedDescriptors.add(descriptor);
            }
            this.providers = List.copyOf(copiedProviders);
            this.descriptors = List.copyOf(copiedDescriptors);
            this.providersByPluginId = Map.copyOf(mappedProviders);
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public List<PluginProvider<?>> providers() {
            return providers;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public List<PluginDescriptor> descriptors() {
            return descriptors;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public <T> List<PluginProvider<? extends T>> providers(final Class<T> componentInterface) {
            Objects.requireNonNull(componentInterface, "componentInterface");
            ArrayList<PluginProvider<? extends T>> matches = new ArrayList<>();
            for (PluginProvider<?> provider : providers) {
                if (componentInterface.equals(provider.componentInterface())) {
                    matches.add(castProvider(provider));
                }
            }
            return List.copyOf(matches);
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public <T> PluginProvider<? extends T> requireProvider(final Class<T> componentInterface, final String pluginId) {
            Objects.requireNonNull(componentInterface, "componentInterface");
            Objects.requireNonNull(pluginId, "pluginId");
            PluginProvider<?> provider = providersByPluginId.get(pluginId);
            if (provider == null) {
                throw new PluginResolutionException("No plugin provider is registered for plugin id: " + pluginId);
            }
            if (!componentInterface.equals(provider.componentInterface())) {
                throw new PluginResolutionException("Plugin provider has component interface "
                        + provider.componentInterface().getName() + " but caller requested " + componentInterface.getName()
                        + " for plugin id: " + pluginId);
            }
            return castProvider(provider);
        }

        @SuppressWarnings("unchecked")
        private static <T> PluginProvider<? extends T> castProvider(final PluginProvider<?> provider) {
            return (PluginProvider<? extends T>) provider;
        }
    }
}

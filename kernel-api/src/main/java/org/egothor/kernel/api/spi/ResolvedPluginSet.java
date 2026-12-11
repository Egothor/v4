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
import java.util.concurrent.locks.ReentrantLock;
import org.egothor.kernel.api.exception.PluginResolutionException;

/**
 * Immutable set of instantiated plugins resolved for one kernel runtime or manifest snapshot.
 *
 * <p>The set owns plugin instances returned by providers. If an instance implements
 * {@link AutoCloseable}, it is closed exactly once when this set is closed. Close order is the
 * reverse of resolution order, which supports dependencies where later-created components depend on
 * earlier-created components. The set itself is a control-plane object; data-plane code should hold
 * direct component references returned by {@link #require(Class, String)} or precomputed structures
 * derived from them.
 *
 * <p><strong>Thread safety:</strong> lookup methods are thread-safe after construction. Closing is
 * idempotent and protected by a narrow {@link ReentrantLock} lifecycle guard.
 */
public final class ResolvedPluginSet implements AutoCloseable {
    private final List<ResolvedPlugin<?>> plugins;
    private final Map<String, ResolvedPlugin<?>> pluginsById;
    private final ReentrantLock lifecycleLock;
    private boolean closed;

    /**
     * Creates a resolved plugin set from already instantiated plugins.
     *
     * @param plugins resolved plugins in creation order
     * @throws NullPointerException if {@code plugins} or any plugin is {@code null}
     * @throws PluginResolutionException if duplicate plugin ids are present
     */
    public ResolvedPluginSet(final List<? extends ResolvedPlugin<?>> plugins) {
        Objects.requireNonNull(plugins, "plugins");
        ArrayList<ResolvedPlugin<?>> copiedPlugins = new ArrayList<>(plugins.size());
        HashMap<String, ResolvedPlugin<?>> mappedPlugins = new HashMap<>(Math.max(16, plugins.size() * 2));
        for (int index = 0; index < plugins.size(); index++) {
            ResolvedPlugin<?> plugin = Objects.requireNonNull(plugins.get(index), "plugins[" + index + "]");
            ResolvedPlugin<?> previous = mappedPlugins.putIfAbsent(plugin.descriptor().pluginId(), plugin);
            if (previous != null) {
                throw new PluginResolutionException("Duplicate resolved plugin id: " + plugin.descriptor().pluginId());
            }
            copiedPlugins.add(plugin);
        }
        this.plugins = List.copyOf(copiedPlugins);
        this.pluginsById = Map.copyOf(mappedPlugins);
        this.lifecycleLock = new ReentrantLock();
    }

    /**
     * Returns all resolved plugins in creation order.
     *
     * @return immutable resolved plugin list
     */
    public List<ResolvedPlugin<?>> plugins() {
        return plugins;
    }

    /**
     * Returns the concrete instance for the requested component interface and plugin id.
     *
     * @param componentInterface component interface class
     * @param pluginId stable plugin identifier
     * @param <T> component interface type
     * @return resolved component instance
     * @throws NullPointerException if any argument is {@code null}
     * @throws PluginResolutionException if no such plugin exists or the component type does not match
     */
    public <T> T require(final Class<T> componentInterface, final String pluginId) {
        Objects.requireNonNull(componentInterface, "componentInterface");
        Objects.requireNonNull(pluginId, "pluginId");
        ResolvedPlugin<?> plugin = pluginsById.get(pluginId);
        if (plugin == null) {
            throw new PluginResolutionException("No resolved plugin exists for plugin id: " + pluginId);
        }
        if (!componentInterface.equals(plugin.componentInterface())) {
            throw new PluginResolutionException("Resolved plugin has component interface "
                    + plugin.componentInterface().getName() + " but caller requested " + componentInterface.getName()
                    + " for plugin id: " + pluginId);
        }
        return componentInterface.cast(plugin.instance());
    }

    /**
     * Returns all instances for the requested component interface in creation order.
     *
     * @param componentInterface component interface class
     * @param <T> component interface type
     * @return immutable instance list
     * @throws NullPointerException if {@code componentInterface} is {@code null}
     */
    public <T> List<T> instances(final Class<T> componentInterface) {
        Objects.requireNonNull(componentInterface, "componentInterface");
        ArrayList<T> matches = new ArrayList<>();
        for (ResolvedPlugin<?> plugin : plugins) {
            if (componentInterface.equals(plugin.componentInterface())) {
                matches.add(componentInterface.cast(plugin.instance()));
            }
        }
        return List.copyOf(matches);
    }

    /**
     * Closes all closeable plugin instances in reverse creation order.
     *
     * @throws PluginResolutionException if one or more plugin instances fail to close
     */
    @Override
    public void close() {
        lifecycleLock.lock();
        try {
            if (closed) {
                return;
            }
            closed = true;
        } finally {
            lifecycleLock.unlock();
        }

        PluginResolutionException failure = closePluginsInReverseOrder();
        if (failure != null) {
            throw failure;
        }
    }

    private PluginResolutionException closePluginsInReverseOrder() {
        PluginResolutionException failure = null;
        for (int index = plugins.size() - 1; index >= 0; index--) {
            ResolvedPlugin<?> plugin = plugins.get(index);
            Object instance = plugin.instance();
            if (instance instanceof AutoCloseable closeable) {
                Exception closeFailure = closePlugin(closeable);
                if (closeFailure != null) {
                    failure = appendCloseFailure(failure, plugin.descriptor().pluginId(), closeFailure);
                }
            }
        }
        return failure;
    }

    @SuppressWarnings({"PMD.AvoidCatchingGenericException", "PMD.DoNotUseThreads"})
    private static Exception closePlugin(final AutoCloseable closeable) {
        try {
            closeable.close();
            return null;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return exception;
        } catch (Exception exception) {
            return exception;
        }
    }

    private static PluginResolutionException appendCloseFailure(final PluginResolutionException failure,
                                                               final String pluginId,
                                                               final Exception closeFailure) {
        if (failure == null) {
            return new PluginResolutionException("Failed to close resolved plugin instance: " + pluginId, closeFailure);
        }
        failure.addSuppressed(closeFailure);
        return failure;
    }
}

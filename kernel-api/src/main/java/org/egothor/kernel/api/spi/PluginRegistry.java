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

import java.util.List;

/**
 * Control-plane registry of discovered plugin providers.
 *
 * <p>The registry is used during kernel bootstrap, configuration validation, and manifest/barrel
 * opening. It is not a data-plane dispatch facility. Once plugins are resolved, readers and
 * executors should hold direct references to concrete codec, scorer, planner, or storage instances.
 */
public interface PluginRegistry {

    /**
     * Returns all registered providers in deterministic iteration order.
     *
     * @return immutable provider list
     */
    List<PluginProvider<?>> providers();

    /**
     * Returns all registered descriptors in deterministic iteration order.
     *
     * @return immutable descriptor list
     */
    List<PluginDescriptor> descriptors();

    /**
     * Returns all providers that create the requested component interface.
     *
     * @param componentInterface component interface class
     * @param <T> component interface type
     * @return immutable provider list, possibly empty
     * @throws NullPointerException if {@code componentInterface} is {@code null}
     */
    <T> List<PluginProvider<? extends T>> providers(Class<T> componentInterface);

    /**
     * Returns the provider with the requested plugin id and component interface.
     *
     * @param componentInterface component interface class
     * @param pluginId stable plugin identifier
     * @param <T> component interface type
     * @return matching provider
     * @throws NullPointerException if any argument is {@code null}
     * @throws org.egothor.kernel.api.exception.PluginResolutionException if no matching provider exists
     */
    <T> PluginProvider<? extends T> requireProvider(Class<T> componentInterface, String pluginId);
}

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

/**
 * Factory and metadata contract for one SPI plugin implementation.
 *
 * <p>A provider is a control-plane object. The kernel discovers providers, validates their
 * descriptors and configuration, invokes {@link #create(PluginCreationContext, PluginConfiguration)}
 * once per resolved configuration, and then injects the created component directly into readers,
 * writers, planners, scorers, or storage backends. Providers, descriptors, and registries must not
 * be consulted from posting or scoring hot loops.
 *
 * <p>Created plugin instances that implement {@link AutoCloseable} are owned by the corresponding
 * {@link ResolvedPluginSet} and are closed when that set is closed. Providers must document any
 * additional resource ownership rules in the created component's public contract.
 *
 * @param <T> public component interface implemented by the created plugin instance
 */
public interface PluginProvider<T> {

    /**
     * Returns immutable plugin metadata.
     *
     * @return plugin descriptor
     */
    PluginDescriptor descriptor();

    /**
     * Returns the public component interface implemented by created instances.
     *
     * @return component interface class
     */
    Class<T> componentInterface();

    /**
     * Creates a concrete plugin instance from validated configuration.
     *
     * <p>The method is invoked during control-plane resolution. Implementations should avoid
     * expensive background work unless the created component explicitly owns and documents it.
     * Implementations must not return {@code null}.
     *
     * @param context immutable creation context
     * @param configuration validated plugin configuration
     * @return concrete component instance
     * @throws NullPointerException if any argument is {@code null}
     */
    T create(PluginCreationContext context, PluginConfiguration configuration);
}

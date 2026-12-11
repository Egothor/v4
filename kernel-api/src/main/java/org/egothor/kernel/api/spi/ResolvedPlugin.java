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

import java.util.Objects;

/**
 * Immutable association between a descriptor, provider, configuration, and created instance.
 *
 * <p>This record is produced by {@link PluginResolver}. It belongs to the control plane and to
 * reader/writer construction. Hot query paths should receive the {@link #instance()} directly or a
 * specialized data structure derived from it.
 *
 * @param descriptor plugin descriptor
 * @param configuration validated plugin configuration
 * @param provider provider that created the instance
 * @param componentInterface public component interface
 * @param instance created component instance
 * @param <T> component interface type
 */
public record ResolvedPlugin<T>(PluginDescriptor descriptor, PluginConfiguration configuration,
                                PluginProvider<? extends T> provider, Class<T> componentInterface, T instance) {

    /**
     * Creates a validated resolved plugin record.
     */
    public ResolvedPlugin {
        descriptor = Objects.requireNonNull(descriptor, "descriptor");
        configuration = Objects.requireNonNull(configuration, "configuration");
        provider = Objects.requireNonNull(provider, "provider");
        componentInterface = Objects.requireNonNull(componentInterface, "componentInterface");
        instance = Objects.requireNonNull(instance, "instance");
        if (!componentInterface.isInstance(instance)) {
            throw new IllegalArgumentException("instance does not implement componentInterface: "
                    + componentInterface.getName());
        }
    }
}

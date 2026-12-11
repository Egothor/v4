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

import java.util.Map;
import java.util.Objects;

/**
 * Immutable configuration values supplied for one plugin instance.
 *
 * <p>The configuration is part of the SPI control plane. It is validated against the provider's
 * {@link ConfigurationParameterDescriptor} declarations before {@link PluginProvider#create} is
 * invoked. Runtime data-plane code must not read deployment configuration maps or perform schema
 * validation while decoding postings, scoring batches, or collecting top-K results.
 *
 * @param pluginId stable plugin identifier to instantiate
 * @param values immutable typed parameter values keyed by schema parameter name
 */
public record PluginConfiguration(String pluginId, Map<String, PluginConfigurationValue> values) {

    /**
     * Creates a validated immutable plugin configuration.
     */
    public PluginConfiguration {
        pluginId = requireNonBlank(pluginId, "pluginId");
        Objects.requireNonNull(values, "values");
        for (Map.Entry<String, PluginConfigurationValue> entry : values.entrySet()) {
            requireNonBlank(entry.getKey(), "values key");
            Objects.requireNonNull(entry.getValue(), "values value for " + entry.getKey());
        }
        values = Map.copyOf(values);
    }

    /**
     * Returns an empty configuration for a plugin that declares no required parameters.
     *
     * @param pluginId stable plugin identifier
     * @return immutable empty configuration
     * @throws NullPointerException if {@code pluginId} is {@code null}
     * @throws IllegalArgumentException if {@code pluginId} is blank
     */
    public static PluginConfiguration empty(final String pluginId) {
        return new PluginConfiguration(pluginId, Map.of());
    }

    private static String requireNonBlank(final String value, final String parameterName) {
        Objects.requireNonNull(value, parameterName);
        if (value.isBlank()) {
            throw new IllegalArgumentException(parameterName + " must not be blank.");
        }
        return value;
    }
}

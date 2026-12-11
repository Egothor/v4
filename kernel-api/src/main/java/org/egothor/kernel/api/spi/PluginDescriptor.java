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
import java.util.Map;
import java.util.Objects;

/**
 * Immutable plugin metadata descriptor used by configuration validation and compatibility checks.
 *
 * <p>The descriptor is part of the control plane. Implementations must resolve descriptors and
 * validate configuration before constructing data-plane readers, decoders, scorers, or executors.
 * The plugin id is a stable identifier, not a hot-loop dispatch key.
 *
 * @param pluginId stable plugin identifier unique within one runtime
 * @param componentType plugin component family
 * @param implementationVersion human-readable implementation version
 * @param persistentFormatVersion persisted binary format version produced by the plugin, or an
 *        empty string when the plugin produces no persistent format
 * @param requiredKernelFeatureSet textual feature set or capability expression required by the
 *        plugin
 * @param compatibilityRange supported kernel API or persistent-format compatibility range
 * @param capabilities immutable plugin capabilities map used by kernel compatibility policies
 * @param configurationSchema immutable schema of accepted configuration parameters
 */
public record PluginDescriptor(String pluginId, PluginComponentType componentType, String implementationVersion,
                               String persistentFormatVersion, String requiredKernelFeatureSet,
                               String compatibilityRange, Map<String, String> capabilities,
                               List<ConfigurationParameterDescriptor> configurationSchema) {

    /**
     * Creates a validated immutable plugin descriptor.
     */
    public PluginDescriptor {
        pluginId = requireNonBlank(pluginId, "pluginId");
        componentType = Objects.requireNonNull(componentType, "componentType");
        implementationVersion = requireNonBlank(implementationVersion, "implementationVersion");
        persistentFormatVersion = Objects.requireNonNull(persistentFormatVersion, "persistentFormatVersion");
        requiredKernelFeatureSet = requireNonBlank(requiredKernelFeatureSet, "requiredKernelFeatureSet");
        compatibilityRange = requireNonBlank(compatibilityRange, "compatibilityRange");
        Objects.requireNonNull(capabilities, "capabilities");
        for (Map.Entry<String, String> entry : capabilities.entrySet()) {
            String key = requireNonBlank(entry.getKey(), "capabilities key");
            String value = Objects.requireNonNull(entry.getValue(), "capabilities value for " + key);
            if (value.isBlank()) {
                throw new IllegalArgumentException("capabilities value must not be blank for key: " + key);
            }
        }
        capabilities = Map.copyOf(capabilities);
        Objects.requireNonNull(configurationSchema, "configurationSchema");
        for (int index = 0; index < configurationSchema.size(); index++) {
            Objects.requireNonNull(configurationSchema.get(index), "configurationSchema[" + index + "]");
        }
        configurationSchema = List.copyOf(configurationSchema);
    }

    private static String requireNonBlank(final String value, final String parameterName) {
        Objects.requireNonNull(value, parameterName);
        if (value.isBlank()) {
            throw new IllegalArgumentException(parameterName + " must not be blank.");
        }
        return value;
    }
}

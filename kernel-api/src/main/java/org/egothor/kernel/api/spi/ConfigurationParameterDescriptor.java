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
import java.util.Objects;

/**
 * Describes one validated configuration parameter accepted by an SPI plugin.
 *
 * <p>The descriptor is immutable and thread-safe. Allowed values are defensively copied. Numeric
 * ranges are represented as text to keep the descriptor independent of the concrete parser used by
 * deployment configuration, while still allowing diagnostics and schema export.
 *
 * @param name stable parameter name
 * @param type declared parameter value type
 * @param required whether the parameter must be provided by configuration
 * @param defaultValue default value as a stable textual representation, or an empty string when no
 *        default exists
 * @param minimumValue minimum accepted value as text, or an empty string when not applicable
 * @param maximumValue maximum accepted value as text, or an empty string when not applicable
 * @param allowedValues immutable list of allowed textual values for enum-like parameters
 * @param description human-readable validation description
 */
public record ConfigurationParameterDescriptor(String name, ConfigurationParameterType type, boolean required,
                                               String defaultValue, String minimumValue, String maximumValue,
                                               List<String> allowedValues, String description) {

    /**
     * Creates a validated immutable configuration parameter descriptor.
     */
    public ConfigurationParameterDescriptor {
        name = requireNonBlank(name, "name");
        type = Objects.requireNonNull(type, "type");
        defaultValue = Objects.requireNonNull(defaultValue, "defaultValue");
        minimumValue = Objects.requireNonNull(minimumValue, "minimumValue");
        maximumValue = Objects.requireNonNull(maximumValue, "maximumValue");
        Objects.requireNonNull(allowedValues, "allowedValues");
        for (int index = 0; index < allowedValues.size(); index++) {
            String allowedValue = Objects.requireNonNull(allowedValues.get(index), "allowedValues[" + index + "]");
            if (allowedValue.isBlank()) {
                throw new IllegalArgumentException("allowedValues[" + index + "] must not be blank.");
            }
        }
        allowedValues = List.copyOf(allowedValues);
        description = requireNonBlank(description, "description");
    }

    private static String requireNonBlank(final String value, final String parameterName) {
        Objects.requireNonNull(value, parameterName);
        if (value.isBlank()) {
            throw new IllegalArgumentException(parameterName + " must not be blank.");
        }
        return value;
    }
}

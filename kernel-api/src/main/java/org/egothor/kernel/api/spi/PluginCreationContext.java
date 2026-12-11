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

import java.time.Clock;
import java.util.Objects;
import org.egothor.kernel.api.KernelVersion;
import org.egothor.kernel.api.configuration.KernelConfiguration;
import org.egothor.kernel.api.schema.SchemaSnapshot;

/**
 * Explicit context supplied while constructing a plugin instance.
 *
 * <p>The context intentionally exposes a narrow, immutable view of kernel state. Providers must not
 * discover global singletons, parse deployment files, start unmanaged threads, or capture mutable
 * kernel internals outside this contract. Component-specific providers may ignore parts of the
 * context that are irrelevant to their component type.
 *
 * @param architectureBaseline kernel architecture baseline used for compatibility diagnostics
 * @param apiContractVersion API contract version used for compatibility diagnostics
 * @param kernelConfiguration immutable kernel configuration profiles
 * @param schemaSnapshot immutable schema snapshot visible to the created plugin
 * @param clock clock for deterministic tests and diagnostic timestamps
 */
public record PluginCreationContext(String architectureBaseline, String apiContractVersion,
                                    KernelConfiguration kernelConfiguration, SchemaSnapshot schemaSnapshot,
                                    Clock clock) {

    /**
     * Creates a validated plugin creation context.
     */
    public PluginCreationContext {
        architectureBaseline = requireNonBlank(architectureBaseline, "architectureBaseline");
        apiContractVersion = requireNonBlank(apiContractVersion, "apiContractVersion");
        kernelConfiguration = Objects.requireNonNull(kernelConfiguration, "kernelConfiguration");
        schemaSnapshot = Objects.requireNonNull(schemaSnapshot, "schemaSnapshot");
        clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Creates a context using the API module's declared version constants.
     *
     * @param kernelConfiguration immutable kernel configuration profiles
     * @param schemaSnapshot immutable schema snapshot
     * @param clock clock used by control-plane diagnostics
     * @return validated plugin creation context
     */
    public static PluginCreationContext current(final KernelConfiguration kernelConfiguration,
                                                final SchemaSnapshot schemaSnapshot, final Clock clock) {
        return new PluginCreationContext(KernelVersion.ARCHITECTURE_BASELINE, KernelVersion.API_CONTRACT_VERSION,
                kernelConfiguration, schemaSnapshot, clock);
    }

    private static String requireNonBlank(final String value, final String parameterName) {
        Objects.requireNonNull(value, parameterName);
        if (value.isBlank()) {
            throw new IllegalArgumentException(parameterName + " must not be blank.");
        }
        return value;
    }
}

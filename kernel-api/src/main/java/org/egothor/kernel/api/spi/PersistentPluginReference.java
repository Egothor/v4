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
 * Persistent identity of the plugin and format that produced an on-disk structure.
 *
 * <p>Barrel metadata, posting frame descriptors, storage manifests, and other persistent records
 * should store this reference instead of a transient provider object. During reader opening the
 * kernel resolves the reference to a compatible provider and then injects the concrete data-plane
 * implementation into readers or executors. The reference itself must never be used as a lookup key
 * inside posting or scoring hot loops.
 *
 * @param pluginId stable plugin identifier
 * @param persistentFormatVersion persistent format version written by the plugin
 * @param configurationHash stable hash of persistent-format-relevant configuration
 */
public record PersistentPluginReference(String pluginId, String persistentFormatVersion, String configurationHash) {

    /**
     * Creates a validated persistent plugin reference.
     */
    public PersistentPluginReference {
        pluginId = requireNonBlank(pluginId, "pluginId");
        persistentFormatVersion = requireNonBlank(persistentFormatVersion, "persistentFormatVersion");
        configurationHash = requireNonBlank(configurationHash, "configurationHash");
    }

    private static String requireNonBlank(final String value, final String parameterName) {
        Objects.requireNonNull(value, parameterName);
        if (value.isBlank()) {
            throw new IllegalArgumentException(parameterName + " must not be blank.");
        }
        return value;
    }
}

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

package org.egothor.document.server;

import java.nio.file.Path;
import java.util.Objects;
import org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime;

/**
 * Configuration for the optional source-key document route family.
 *
 * <p>Enabled routes use the document store's default domain and append disclosure audit
 * events to the configured audit file. The operational summary omits the storage and audit
 * paths. Disabled configurations expose only health routes.</p>
 *
 * @param enabled whether source-key routes are enabled
 * @param runtimeConfiguration source-key runtime configuration for the default domain,
 *        or {@code null} if disabled
 * @param auditPath append-only audit file path, or {@code null} if disabled
 */
public record EgothorDocumentServerSourceKeyRoutesConfiguration(
        boolean enabled,
        DocumentServerSourceKeyRuntime.Configuration runtimeConfiguration,
        Path auditPath) {

    /**
     * Creates a validated source-key route configuration.
     *
     * @throws NullPointerException if routes are enabled and either configuration or audit path
     *         is {@code null}
     * @throws IllegalArgumentException if the domain is not the default domain, or if routes are
     *         disabled and either configuration or audit path is present
     */
    public EgothorDocumentServerSourceKeyRoutesConfiguration {
        if (enabled) {
            runtimeConfiguration = Objects.requireNonNull(runtimeConfiguration, "runtimeConfiguration");
            if (!DocumentServerSourceKeyRuntime.DEFAULT_DOCUMENT_STORE_DOMAIN.equals(runtimeConfiguration.domainId())) {
                throw new IllegalArgumentException("The baseline document-server supports only the default domain.");
            }
            auditPath = Objects.requireNonNull(auditPath, "auditPath");
        } else if (runtimeConfiguration != null || auditPath != null) {
            throw new IllegalArgumentException("Disabled source-key routes must not carry route configuration.");
        }
    }

    /**
     * Returns a disabled source-key route configuration.
     *
     * @return disabled configuration
     */
    public static EgothorDocumentServerSourceKeyRoutesConfiguration disabled() {
        return new EgothorDocumentServerSourceKeyRoutesConfiguration(false, null, null);
    }

    /**
     * Returns an enabled source-key route configuration.
     *
     * @param runtimeConfiguration runtime configuration
     * @param auditPath append-only audit file path
     * @return enabled configuration
     * @throws NullPointerException if either argument is {@code null}
     * @throws IllegalArgumentException if the configured domain is not the default domain
     */
    public static EgothorDocumentServerSourceKeyRoutesConfiguration enabled(
            final DocumentServerSourceKeyRuntime.Configuration runtimeConfiguration,
            final Path auditPath) {
        return new EgothorDocumentServerSourceKeyRoutesConfiguration(true, runtimeConfiguration, auditPath);
    }

    /**
     * Returns a safe path-free operational summary.
     *
     * @return safe operational summary
     */
    public String safeSummary() {
        if (!enabled) {
            return "sourceKeyRoutes=disabled";
        }
        return "sourceKeyRoutes=enabled"
                + ", maxPayloadBytes=" + runtimeConfiguration.maxPayloadBytes()
                + ", maxVersionCount=" + runtimeConfiguration.maxVersionCount()
                + ", maxSnippetTokenCount=" + runtimeConfiguration.maxSnippetTokenCount();
    }
}

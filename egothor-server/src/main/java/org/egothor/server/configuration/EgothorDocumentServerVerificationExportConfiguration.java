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

package org.egothor.server.configuration;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Optional public verification-material export configuration for {@code egothor-server}.
 *
 * <p>When enabled, the server writes a K10c-compatible public descriptor to the exact
 * operator-configured filename. The configured path is not exposed in safe diagnostics. The export
 * contains no private signing material, secrets, bearer tokens, cookies, or signing-capable
 * references.</p>
 *
 * @param enabled whether descriptor export is enabled
 * @param exportPath explicit full-path filename when enabled, otherwise an internal disabled
 *        sentinel that is never used for I/O
 */
public record EgothorDocumentServerVerificationExportConfiguration(boolean enabled, Path exportPath) {

    private static final Path DISABLED_EXPORT_PATH = Path.of("__disabled_document_server_verification_export__");

    /**
     * Creates a validated export configuration.
     *
     * @throws IllegalArgumentException if enabled export has no valid path
     */
    public EgothorDocumentServerVerificationExportConfiguration {
        if (enabled) {
            exportPath = Objects.requireNonNull(exportPath, "exportPath").normalize();
            if (exportPath.toString().isBlank()) {
                throw new IllegalArgumentException("Document-server verification material export path is invalid.");
            }
            if (!exportPath.isAbsolute()) {
                throw new IllegalArgumentException(
                        "Document-server verification material export path must be an absolute filename.");
            }
        } else {
            exportPath = DISABLED_EXPORT_PATH;
        }
    }

    /**
     * Returns the disabled configuration.
     *
     * @return disabled export configuration
     */
    public static EgothorDocumentServerVerificationExportConfiguration disabled() {
        return new EgothorDocumentServerVerificationExportConfiguration(false, null);
    }

    /**
     * Returns an enabled configuration for the supplied explicit filename.
     *
     * @param exportPath explicit full-path filename
     * @return enabled export configuration
     */
    public static EgothorDocumentServerVerificationExportConfiguration configured(final Path exportPath) {
        return new EgothorDocumentServerVerificationExportConfiguration(true, exportPath);
    }

    /**
     * Returns a non-secret diagnostic summary.
     *
     * @return safe export summary without the configured path
     */
    public String safeSummary() {
        return "documentServerVerificationExportEnabled=" + enabled;
    }
}

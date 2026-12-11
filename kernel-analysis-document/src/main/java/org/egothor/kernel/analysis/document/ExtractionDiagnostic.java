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

package org.egothor.kernel.analysis.document;

import java.util.Objects;

/**
 * One bounded, safe extraction diagnostic.
 *
 * <p>The diagnostic is intentionally closed-code and text-limited. It must not carry raw source
 * content, raw document bytes, local paths, credentials, tokens, stack traces, parser class names,
 * external resource contents, or dependency-specific internal objects.</p>
 *
 * @param code stable diagnostic code
 * @param severity diagnostic severity
 * @param message bounded safe message
 */
public record ExtractionDiagnostic(
        ExtractionDiagnosticCode code,
        ExtractionDiagnosticSeverity severity,
        String message) {

    /**
     * Creates a diagnostic record.
     *
     * @param code stable diagnostic code
     * @param severity diagnostic severity
     * @param message bounded safe message
     * @throws NullPointerException if a required argument is {@code null}
     * @throws IllegalArgumentException if the message is blank, too long, or contains unsupported
     *         control characters
     */
    public ExtractionDiagnostic {
        code = Objects.requireNonNull(code, "code");
        severity = Objects.requireNonNull(severity, "severity");
        message = DocumentText.safeMessage(message);
    }

    /**
     * Creates a default diagnostic for the supplied code and severity.
     *
     * @param code stable diagnostic code
     * @param severity diagnostic severity
     * @return safe diagnostic
     */
    public static ExtractionDiagnostic of(
            final ExtractionDiagnosticCode code,
            final ExtractionDiagnosticSeverity severity) {
        return new ExtractionDiagnostic(code, severity, DocumentText.safeTextPreviewFree(code));
    }
}

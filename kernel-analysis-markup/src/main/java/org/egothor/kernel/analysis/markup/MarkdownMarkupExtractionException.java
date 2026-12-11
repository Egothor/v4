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

package org.egothor.kernel.analysis.markup;

import java.util.Objects;

/**
 * Exception thrown when Markdown extraction cannot produce a result under the selected policy.
 *
 * <p>The exception message is intentionally bounded and safe. It does not include raw Markdown
 * source text, link targets, image targets, local paths, or unbounded parser snippets. Attached
 * diagnostics follow the same safety rules and are retained according to the configured diagnostic
 * limit.</p>
 */
public final class MarkdownMarkupExtractionException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    private final transient MarkupDiagnostics diagnostics;

    /**
     * Creates a Markdown extraction exception.
     *
     * @param message safe developer-facing failure message
     * @param diagnostics bounded extraction diagnostics
     * @throws NullPointerException if {@code message} or {@code diagnostics} is {@code null}
     */
    public MarkdownMarkupExtractionException(
            final String message,
            final MarkupDiagnostics diagnostics) {
        super(Objects.requireNonNull(message, "message"));
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
    }

    /**
     * Returns bounded diagnostics associated with the extraction failure.
     *
     * @return extraction diagnostics
     */
    public MarkupDiagnostics diagnostics() {
        return this.diagnostics;
    }
}

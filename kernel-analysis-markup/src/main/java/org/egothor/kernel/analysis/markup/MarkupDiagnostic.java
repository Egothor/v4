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
 * One bounded, safe extraction diagnostic.
 *
 * <p>Diagnostics must describe parser or extraction conditions without including raw source
 * content, secrets, or unbounded snippets. Source offsets are optional and are character offsets in
 * the extractor input when present.</p>
 *
 * @param code stable diagnostic code
 * @param severity diagnostic severity
 * @param message bounded safe diagnostic message
 * @param sourceStartOffset zero-based source character offset, or
 *        {@link ExtractedMarkupValue#UNKNOWN_SOURCE_OFFSET} when absent
 * @param sourceEndOffset exclusive zero-based source character offset, or
 *        {@link ExtractedMarkupValue#UNKNOWN_SOURCE_OFFSET} when absent
 */
public record MarkupDiagnostic(
        MarkupDiagnosticCode code,
        MarkupDiagnosticSeverity severity,
        String message,
        long sourceStartOffset,
        long sourceEndOffset) {

    private static final int MAX_MESSAGE_CHARS = 256;

    /**
     * Creates a diagnostic record.
     *
     * @param code stable diagnostic code
     * @param severity diagnostic severity
     * @param message bounded safe diagnostic message
     * @param sourceStartOffset source start offset, or unknown
     * @param sourceEndOffset exclusive source end offset, or unknown
     * @throws NullPointerException if {@code code}, {@code severity}, or {@code message} is
     *         {@code null}
     * @throws IllegalArgumentException if the message is blank, too long, contains control
     *         characters, or the offset range is inconsistent
     */
    public MarkupDiagnostic {
        code = Objects.requireNonNull(code, "code");
        severity = Objects.requireNonNull(severity, "severity");
        message = MarkupText.requireBoundedText(message, "message", MAX_MESSAGE_CHARS);
        requireOffsetRange(sourceStartOffset, sourceEndOffset);
    }

    private static void requireOffsetRange(final long sourceStartOffset, final long sourceEndOffset) {
        if (sourceStartOffset == ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET
                && sourceEndOffset == ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET) {
            return;
        }
        if (sourceStartOffset < 0L || sourceEndOffset < 0L || sourceEndOffset < sourceStartOffset) {
            throw new IllegalArgumentException("diagnostic source range must be unknown or a non-negative ordered range.");
        }
    }
}

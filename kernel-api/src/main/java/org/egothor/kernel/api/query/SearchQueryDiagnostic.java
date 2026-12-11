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

package org.egothor.kernel.api.query;

import java.util.Objects;

/**
 * Immutable public diagnostic for query-string parsing, binding, unsupported-shape rejection, or
 * fail-closed execution.
 *
 * <p>Diagnostics are query-scoped, bounded, immutable, and thread-safe. They must not contain
 * stored fields, raw document text, credentials, secrets, personally identifiable information, or
 * mutable execution state. Source offsets are Java {@code String} character offsets into the query
 * string that produced the diagnostic. The implementation does not retain the original query.</p>
 *
 * @param code stable machine-readable diagnostic code
 * @param severity diagnostic severity
 * @param startOffset inclusive source offset, or {@code 0} when no precise span is available
 * @param endOffset exclusive source offset, greater than or equal to {@code startOffset}
 * @param message bounded developer-facing diagnostic message
 */
public record SearchQueryDiagnostic(
        SearchQueryDiagnosticCode code,
        SearchQueryDiagnosticSeverity severity,
        int startOffset,
        int endOffset,
        String message) {

    /**
     * Maximum retained diagnostic message length.
     */
    public static final int MAX_MESSAGE_LENGTH = 512;

    /**
     * Creates a validated immutable query-string diagnostic.
     *
     * @throws NullPointerException if {@code code}, {@code severity}, or {@code message} is
     *         {@code null}
     * @throws IllegalArgumentException if offsets are invalid, {@code message} is empty, or
     *         {@code message} exceeds {@link #MAX_MESSAGE_LENGTH}
     */
    public SearchQueryDiagnostic {
        code = Objects.requireNonNull(code, "code");
        severity = Objects.requireNonNull(severity, "severity");
        if (startOffset < 0) {
            throw new IllegalArgumentException("startOffset must be non-negative: " + startOffset);
        }
        if (endOffset < startOffset) {
            throw new IllegalArgumentException("endOffset must be greater than or equal to startOffset.");
        }
        message = Objects.requireNonNull(message, "message");
        if (message.isEmpty()) {
            throw new IllegalArgumentException("message must not be empty.");
        }
        if (message.length() > MAX_MESSAGE_LENGTH) {
            throw new IllegalArgumentException("message exceeds maximum diagnostic length.");
        }
    }
}

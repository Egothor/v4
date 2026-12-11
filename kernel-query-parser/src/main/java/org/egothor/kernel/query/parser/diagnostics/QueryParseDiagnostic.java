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

package org.egothor.kernel.query.parser.diagnostics;

import java.util.Objects;
import org.egothor.kernel.query.parser.ast.SourceSpan;

/**
 * Structured parser diagnostic.
 *
 * <p>Diagnostics are bounded by {@code QueryParseOptions}. Messages are developer-facing,
 * deterministic, and do not include unbounded query text, document content, stored metadata,
 * credentials, secrets, or personally identifiable information. The source span identifies where
 * the diagnostic applies in the original query string.</p>
 *
 * <p>Parser-produced error diagnostics use {@link QueryDiagnosticSeverity#ERROR} with
 * {@link QueryRecoveryAction#NONE}. Parser-produced syntax recovery diagnostics use
 * {@link QueryDiagnosticSeverity#WARNING} with the recovery action that describes the local repair.
 * {@link QueryRecoveryAction#TRUNCATED_DIAGNOSTICS} reports diagnostic retention truncation, not a
 * syntax recovery step. The public constructor validates nullness and message emptiness only so
 * tests and future parser versions can construct diagnostic combinations deliberately.</p>
 *
 * @param code stable machine-readable diagnostic code
 * @param severity diagnostic severity
 * @param sourceSpan source span associated with the diagnostic
 * @param message bounded developer-facing message
 * @param recoveryAction recovery action, or {@link QueryRecoveryAction#NONE}
 */
public record QueryParseDiagnostic(
        QueryDiagnosticCode code,
        QueryDiagnosticSeverity severity,
        SourceSpan sourceSpan,
        String message,
        QueryRecoveryAction recoveryAction) {

    /**
     * Creates a validated parser diagnostic.
     *
     * @throws NullPointerException if {@code code}, {@code severity}, {@code sourceSpan},
     *         {@code message}, or {@code recoveryAction} is {@code null}
     * @throws IllegalArgumentException if {@code message} is empty
     */
    public QueryParseDiagnostic {
        code = Objects.requireNonNull(code, "code");
        severity = Objects.requireNonNull(severity, "severity");
        sourceSpan = Objects.requireNonNull(sourceSpan, "sourceSpan");
        message = Objects.requireNonNull(message, "message");
        recoveryAction = Objects.requireNonNull(recoveryAction, "recoveryAction");
        if (message.isEmpty()) {
            throw new IllegalArgumentException("message must not be empty.");
        }
    }
}

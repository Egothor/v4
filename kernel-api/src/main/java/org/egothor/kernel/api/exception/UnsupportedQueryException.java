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

package org.egothor.kernel.api.exception;

import org.egothor.kernel.api.query.SearchDiagnostics;

/**
 * Thrown when a query requires a capability that is not available for the target field, barrel, or
 * runtime configuration.
 *
 * <p>This exception represents a fail-closed query rejection, not a partial success. Typical causes
 * include a field without the required prefix capability, an unsupported wildcard shape, an
 * expansion limit that is invalid for the selected strategy, unavailable required local lexicon
 * evidence, or a bounded implementation resource limit. Search implementations should throw this
 * exception before posting execution when the requested query semantics cannot be honored
 * safely.</p>
 *
 * <p>The optional {@link #diagnostics()} value is safe public query diagnostics. It must not contain
 * stored fields, raw document text, credentials, secrets, or mutable execution state. Instances are
 * not mutable except for standard {@link Throwable} state such as suppressed exceptions and stack
 * trace data. The diagnostics field is transient; after Java serialization round-trip,
 * {@link #diagnostics()} returns {@link SearchDiagnostics#empty()}.</p>
 */
public final class UnsupportedQueryException extends KernelException {
    private static final long serialVersionUID = 1L;

    private final transient SearchDiagnostics diagnostics;

    /**
     * Creates an exception with a diagnostic message.
     *
     * @param message diagnostic message suitable for operators and developers; should not contain
     *        secrets, raw document text, or sensitive file contents
     */
    public UnsupportedQueryException(final String message) {
        super(message);
        this.diagnostics = SearchDiagnostics.empty();
    }

    /**
     * Creates an exception with a diagnostic message and query diagnostics.
     *
     * @param message diagnostic message suitable for operators and developers; should not contain
     *        secrets, raw document text, or sensitive file contents
     * @param diagnostics safe immutable query diagnostics; must not be {@code null}
     * @throws NullPointerException if {@code diagnostics} is {@code null}
     */
    public UnsupportedQueryException(final String message, final SearchDiagnostics diagnostics) {
        super(message);
        this.diagnostics = java.util.Objects.requireNonNull(diagnostics, "diagnostics");
    }

    /**
     * Creates an exception with a diagnostic message and root cause.
     *
     * @param message diagnostic message suitable for operators and developers; should not contain
     *        secrets, raw document text, or sensitive file contents
     * @param cause underlying cause; may be {@code null}
     */
    public UnsupportedQueryException(final String message, final Throwable cause) {
        super(message, cause);
        this.diagnostics = SearchDiagnostics.empty();
    }

    /**
     * Creates an exception with a diagnostic message, root cause, and query diagnostics.
     *
     * @param message diagnostic message suitable for operators and developers; should not contain
     *        secrets, raw document text, or sensitive file contents
     * @param cause underlying cause; may be {@code null}
     * @param diagnostics safe immutable query diagnostics; must not be {@code null}
     * @throws NullPointerException if {@code diagnostics} is {@code null}
     */
    public UnsupportedQueryException(
            final String message,
            final Throwable cause,
            final SearchDiagnostics diagnostics) {
        super(message, cause);
        this.diagnostics = java.util.Objects.requireNonNull(diagnostics, "diagnostics");
    }

    /**
     * Returns safe query diagnostics associated with the failure.
     *
     * <p>The returned object is immutable and query-scoped. It may include prefix expansion failure
     * information such as unsupported wildcard shape, fail-closed hard-limit overflow, or omitted
     * barrels when degraded execution was explicitly allowed. It never grants access to execution
     * resources and may be empty when diagnostics were not supplied or this exception was
     * deserialized.</p>
     *
     * @return immutable diagnostics, or an empty diagnostics object when none are available
     */
    public SearchDiagnostics diagnostics() {
        if (this.diagnostics == null) {
            return SearchDiagnostics.empty();
        }
        return this.diagnostics;
    }
}

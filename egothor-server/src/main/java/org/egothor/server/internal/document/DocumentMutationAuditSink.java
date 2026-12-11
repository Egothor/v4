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

package org.egothor.server.internal.document;

import java.util.Objects;

/**
 * Internal sink for redacted T11 document mutation audit summaries.
 */
@FunctionalInterface
public interface DocumentMutationAuditSink {

    /**
     * Records a document mutation audit event.
     *
     * @param event redacted audit event
     */
    void record(DocumentMutationAuditEvent event);

    /**
     * Returns the audit sink wiring mode.
     *
     * @return sink mode
     */
    default DocumentMutationAuditSinkMode mode() {
        return DocumentMutationAuditSinkMode.NON_DURABLE;
    }

    /**
     * Returns a sink explicitly wired as durable mutation audit storage.
     *
     * <p>A plain lambda or arbitrary implementation is intentionally non-durable by default. This
     * wrapper is the only generic way for tests and bridges to mark a delegate as durable.</p>
     *
     * @param delegate sink that appends to durable storage or a test-controlled durable substitute
     * @return durable audit sink
     */
    static DocumentMutationAuditSink durable(final DocumentMutationAuditSink delegate) {
        final DocumentMutationAuditSink sink = Objects.requireNonNull(delegate, "delegate");
        return new DocumentMutationAuditSink() {
            @Override
            public void record(final DocumentMutationAuditEvent event) {
                sink.record(event);
            }

            @Override
            public DocumentMutationAuditSinkMode mode() {
                return DocumentMutationAuditSinkMode.DURABLE;
            }
        };
    }

    /**
     * Returns a sink that explicitly represents disabled mutation audit.
     *
     * @return disabled audit sink
     */
    static DocumentMutationAuditSink disabledExplicit() {
        return new DocumentMutationAuditSink() {
            @Override
            public void record(final DocumentMutationAuditEvent event) {
                // Explicit no-op for indexes whose mutation audit policy is disabled.
            }

            @Override
            public DocumentMutationAuditSinkMode mode() {
                return DocumentMutationAuditSinkMode.DISABLED_EXPLICIT;
            }
        };
    }

    /**
     * Returns a sink that intentionally drops document mutation audit events.
     *
     * @return no-op audit sink
     */
    static DocumentMutationAuditSink noOp() {
        return new DocumentMutationAuditSink() {
            @Override
            public void record(final DocumentMutationAuditEvent event) {
                // Explicit no-op for tests only; audit-enabled indexes must fail closed with this mode.
            }

            @Override
            public DocumentMutationAuditSinkMode mode() {
                return DocumentMutationAuditSinkMode.TEST_ONLY_NOOP;
            }
        };
    }
}

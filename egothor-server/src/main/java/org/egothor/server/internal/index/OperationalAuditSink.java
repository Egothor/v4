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

package org.egothor.server.internal.index;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * Internal sink for T15 operational audit summaries.
 */
@FunctionalInterface
public interface OperationalAuditSink {

    /**
     * Records an operational audit event.
     *
     * @param event redacted event
     */
    void record(OperationalAuditEvent event);

    /**
     * Returns a bounded readiness summary for this audit sink.
     *
     * <p>The default is deliberately degraded because a plain function reference does not prove that a
     * durable T8 audit bridge is configured. Production bridges and tests that intentionally provide a
     * usable sink can opt in through {@link #available(Consumer)}.</p>
     *
     * @return safe audit readiness component
     */
    default OperationalComponentSummary readinessComponent() {
        return new OperationalComponentSummary(
                OperationalComponent.AUDIT,
                OperationalReadinessState.DEGRADED,
                OperationalReason.AUDIT_UNAVAILABLE,
                0);
    }

    /**
     * Returns an explicit no-op operational audit sink.
     *
     * @return no-op sink
     */
    static OperationalAuditSink noOp() {
        return new OperationalAuditSink() {
            @Override
            public void record(final OperationalAuditEvent event) {
                // Explicit no-op for tests and deployments that have not wired durable audit storage.
            }
        };
    }

    /**
     * Returns an operational audit sink backed by a configured recording path.
     *
     * @param delegate event consumer
     * @return audit sink that reports the audit component as available
     */
    static OperationalAuditSink available(final Consumer<OperationalAuditEvent> delegate) {
        final Consumer<OperationalAuditEvent> sink = Objects.requireNonNull(delegate, "delegate");
        return new OperationalAuditSink() {
            @Override
            public void record(final OperationalAuditEvent event) {
                sink.accept(event);
            }

            @Override
            public OperationalComponentSummary readinessComponent() {
                return new OperationalComponentSummary(
                        OperationalComponent.AUDIT,
                        OperationalReadinessState.READY,
                        OperationalReason.OK,
                        1);
            }
        };
    }
}

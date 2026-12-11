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

package org.egothor.server.internal.audit;

import java.nio.file.Path;
import java.time.Clock;
import java.util.Objects;
import org.egothor.server.internal.security.SecurityAdministrationAuditEvent;
import org.egothor.server.internal.security.SecurityAdministrationAuditSink;

/**
 * Bridge from T14 security-administration summaries to the T8 canonical audit log path.
 */
public final class SecurityAdministrationAuditBridge {

    private SecurityAdministrationAuditBridge() {
    }

    /**
     * Opens a regulated fail-closed audit sink backed by the canonical audit log store.
     *
     * @param serverRoot server root directory
     * @param clock deterministic clock used for event timestamps
     * @return security-administration audit sink
     */
    public static SecurityAdministrationAuditSink regulated(final Path serverRoot, final Clock clock) {
        final AuditLogConfiguration configuration = AuditLogConfiguration.regulated(
                Objects.requireNonNull(serverRoot, "serverRoot"),
                Objects.requireNonNull(clock, "clock"));
        final AuditLogStore store = AuditLogStoreRegistry.openShared(configuration);
        final AuditEventProducer producer = new AuditEventProducer(configuration.redactionProfile(), clock);
        return event -> store.append(producer.securityAdministration(
                AuditContext.fixed("req-t14-security-admin", "corr-t14-security-admin"),
                event.actorSubjectId(),
                event.targetKind(),
                event.targetId(),
                event.operation().name(),
                outcome(event),
                event.reason().name(),
                event.payload()));
    }

    private static AuditOutcome outcome(final SecurityAdministrationAuditEvent event) {
        return switch (event.status()) {
            case SUCCESS -> AuditOutcome.SUCCESS;
            case DENIED -> AuditOutcome.DENY;
            case UNSUPPORTED -> AuditOutcome.DISABLED;
            default -> AuditOutcome.FAILURE;
        };
    }
}

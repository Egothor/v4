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

package org.egothor.server.internal.security;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/**
 * Redacted audit summary for one internal T14 security-administration operation.
 *
 * @param eventTime event time
 * @param operation operation name
 * @param actorSubjectId safe actor subject id
 * @param targetKind bounded target kind
 * @param targetId safe target identifier or an opaque marker
 * @param status terminal status
 * @param reason safe reason code
 * @param payload bounded redacted payload
 */
public record SecurityAdministrationAuditEvent(
        Instant eventTime,
        SecurityAdministrationOperation operation,
        String actorSubjectId,
        String targetKind,
        String targetId,
        SecurityAdministrationStatus status,
        SecurityAdministrationReason reason,
        Map<String, String> payload) {

    /**
     * Creates a validated redacted audit event.
     */
    public SecurityAdministrationAuditEvent {
        eventTime = Objects.requireNonNull(eventTime, "eventTime");
        operation = Objects.requireNonNull(operation, "operation");
        actorSubjectId = SecurityAdministrationValidation.safeIdentifier(actorSubjectId, "actorSubjectId");
        targetKind = SecurityAdministrationValidation.safeToken(targetKind, "targetKind");
        targetId = SecurityAdministrationValidation.safeIdentifier(targetId, "targetId");
        status = Objects.requireNonNull(status, "status");
        reason = Objects.requireNonNull(reason, "reason");
        payload = Map.copyOf(Objects.requireNonNull(payload, "payload"));
    }
}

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

import java.time.Instant;
import java.util.Map;

/**
 * Redacted T15 operational audit summary.
 *
 * @param eventTime event time
 * @param action operational action
 * @param actorSubjectId actor subject id
 * @param targetKind safe target kind
 * @param targetId safe target id or {@code hidden}
 * @param status terminal status
 * @param reason safe reason
 * @param payload closed-set bounded payload
 */
public record OperationalAuditEvent(
        Instant eventTime,
        OperationalAction action,
        String actorSubjectId,
        String targetKind,
        String targetId,
        OperationalStatus status,
        OperationalReason reason,
        Map<String, String> payload) {

    /**
     * Creates a validated operational audit event.
     */
    public OperationalAuditEvent {
        eventTime = IndexValidation.validateInstant(eventTime, "eventTime");
        action = java.util.Objects.requireNonNull(action, "action");
        actorSubjectId = IndexValidation.validateReference(actorSubjectId, "actorSubjectId");
        targetKind = IndexValidation.validateReference(targetKind, "targetKind");
        targetId = IndexValidation.validateReference(targetId, "targetId");
        status = java.util.Objects.requireNonNull(status, "status");
        reason = java.util.Objects.requireNonNull(reason, "reason");
        payload = Map.copyOf(java.util.Objects.requireNonNull(payload, "payload"));
    }
}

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

import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/**
 * Redacted audit event payload before storage assigns sequence and hash-chain fields.
 *
 * @param eventTime event timestamp
 * @param eventType event type
 * @param requestId request id
 * @param correlationId correlation id
 * @param actor redacted actor summary
 * @param resource redacted resource summary
 * @param action bounded action id
 * @param outcome bounded outcome
 * @param reasonCode bounded reason code
 * @param redactionProfile applied redaction profile
 * @param payload redacted string-only payload
 */
record AuditEventData(
        Instant eventTime,
        AuditEventType eventType,
        AuditRequestId requestId,
        AuditCorrelationId correlationId,
        String actor,
        String resource,
        String action,
        AuditOutcome outcome,
        String reasonCode,
        AuditRedactionProfile redactionProfile,
        Map<String, String> payload) {

    AuditEventData {
        eventTime = AuditValidation.validateInstant(eventTime, "eventTime");
        eventType = Objects.requireNonNull(eventType, "eventType");
        if (eventType.lifecycle() != AuditEventLifecycle.ACTIVE) {
            throw new AuditException("Only active audit event types can be emitted.");
        }
        actor = AuditValidation.validatePayloadValue(actor, "actor");
        resource = AuditValidation.validatePayloadValue(resource, "resource");
        action = AuditValidation.validateReference(action, "action");
        outcome = Objects.requireNonNull(outcome, "outcome");
        reasonCode = AuditValidation.validateReference(reasonCode, "reasonCode");
        redactionProfile = Objects.requireNonNull(redactionProfile, "redactionProfile");
        payload = AuditValidation.validatePayload(payload);
    }
}

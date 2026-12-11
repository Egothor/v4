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
 * Stored canonical audit event record.
 */
record AuditEventRecord(
        int eventVersion,
        long eventSequence,
        String segmentId,
        long segmentSequence,
        Instant eventTime,
        AuditEventType eventType,
        String requestId,
        String correlationId,
        String actor,
        String resource,
        String action,
        AuditOutcome outcome,
        String reasonCode,
        AuditRedactionProfile redactionProfile,
        Map<String, String> payload,
        String previousEventHash,
        String eventHash) {

    AuditEventRecord {
        if (eventVersion != AuditValidation.EVENT_VERSION) {
            throw new AuditException("Audit event version is unsupported.");
        }
        eventSequence = AuditValidation.validatePositiveLong(eventSequence, "eventSequence");
        segmentId = AuditValidation.validateReference(segmentId, "segmentId");
        segmentSequence = AuditValidation.validatePositiveLong(segmentSequence, "segmentSequence");
        eventTime = AuditValidation.validateInstant(eventTime, "eventTime");
        eventType = Objects.requireNonNull(eventType, "eventType");
        requestId = AuditValidation.validateRequestId(requestId, "requestId");
        correlationId = AuditValidation.validateRequestId(correlationId, "correlationId");
        actor = AuditValidation.validatePayloadValue(actor, "actor");
        resource = AuditValidation.validatePayloadValue(resource, "resource");
        action = AuditValidation.validateReference(action, "action");
        outcome = Objects.requireNonNull(outcome, "outcome");
        reasonCode = AuditValidation.validateReference(reasonCode, "reasonCode");
        redactionProfile = Objects.requireNonNull(redactionProfile, "redactionProfile");
        payload = AuditValidation.validatePayload(payload);
        if (!AuditHashes.isSha256Hex(previousEventHash)) {
            throw new AuditException("previousEventHash is not a SHA-256 hex value.");
        }
        if (!AuditHashes.isSha256Hex(eventHash)) {
            throw new AuditException("eventHash is not a SHA-256 hex value.");
        }
    }
}

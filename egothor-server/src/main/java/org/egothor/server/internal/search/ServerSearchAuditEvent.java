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

package org.egothor.server.internal.search;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/**
 * Redacted search audit summary.
 *
 * @param eventTime event time
 * @param requestId safe bounded request id
 * @param correlationId safe bounded correlation id
 * @param actorSubjectId actor subject id
 * @param indexId physical index or named metaindex audit target ID
 * @param operation search operation name
 * @param outcome safe outcome
 * @param reasonCode safe reason code
 * @param payload redacted bounded payload
 */
public record ServerSearchAuditEvent(
        Instant eventTime,
        String requestId,
        String correlationId,
        String actorSubjectId,
        String indexId,
        String operation,
        String outcome,
        String reasonCode,
        Map<String, String> payload) {

    /**
     * Creates a validated redacted audit event.
     */
    public ServerSearchAuditEvent {
        eventTime = Objects.requireNonNull(eventTime, "eventTime");
        requestId = ServerSearchValidation.requireText(requestId, "requestId", 128);
        correlationId = ServerSearchValidation.requireText(correlationId, "correlationId", 128);
        actorSubjectId = ServerSearchValidation.requireText(actorSubjectId, "actorSubjectId", 128);
        indexId = ServerSearchValidation.requireAuditTargetId(indexId);
        operation = ServerSearchValidation.requireText(operation, "operation", 64);
        outcome = ServerSearchValidation.requireText(outcome, "outcome", 64);
        reasonCode = ServerSearchValidation.requireText(reasonCode, "reasonCode", 64);
        payload = Map.copyOf(Objects.requireNonNull(payload, "payload"));
    }
}

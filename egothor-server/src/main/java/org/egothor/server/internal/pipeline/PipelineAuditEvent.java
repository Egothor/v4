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

package org.egothor.server.internal.pipeline;

import java.time.Instant;
import java.util.Map;

/**
 * Redacted pipeline audit summary emitted by the T9 service layer.
 *
 * <p>The record is immutable and contains only safe identifiers and bounded status metadata. Raw
 * pipeline descriptor JSON, simulation input, token previews, scripts, class names, plugin URLs,
 * private paths, and stack traces are outside this contract.</p>
 *
 * @param eventTime event time
 * @param operation pipeline operation
 * @param actorSubjectId actor subject id
 * @param pipelineId target pipeline id
 * @param version target version
 * @param outcome safe outcome string
 * @param reasonCode safe reason code
 * @param payload redacted payload
 */
public record PipelineAuditEvent(
        Instant eventTime,
        PipelineOperation operation,
        String actorSubjectId,
        String pipelineId,
        int version,
        String outcome,
        String reasonCode,
        Map<String, String> payload) {

    /**
     * Creates a validated redacted pipeline audit event.
     */
    public PipelineAuditEvent {
        eventTime = java.util.Objects.requireNonNull(eventTime, "eventTime");
        operation = java.util.Objects.requireNonNull(operation, "operation");
        actorSubjectId = PipelineValidation.validateText(actorSubjectId, "actorSubjectId", 128, false);
        pipelineId = PipelineValidation.validatePipelineId(pipelineId);
        version = PipelineValidation.validateNonNegativeInt(version, "version");
        outcome = PipelineValidation.validateReference(outcome, "outcome");
        reasonCode = PipelineValidation.validateReference(reasonCode, "reasonCode");
        payload = Map.copyOf(java.util.Objects.requireNonNull(payload, "payload"));
    }
}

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
import org.egothor.server.internal.pipeline.PipelineAuditEvent;
import org.egothor.server.internal.pipeline.PipelineAuditSink;

/**
 * Bridge from T9 pipeline administration summaries to the T8 canonical audit log path.
 *
 * <p>The bridge preserves the pipeline package's redacted event boundary while serializing events
 * through the regulated audit log store used by the other server administration surfaces. It does
 * not accept raw simulation input, token output, descriptor JSON, paths, scripts, class names, or
 * provider details.</p>
 */
public final class PipelineAuditBridge {

    private static final String EMPTY_DESCRIPTOR_FINGERPRINT = "sha256:" + "0".repeat(64);

    private PipelineAuditBridge() {
    }

    /**
     * Opens a regulated fail-closed pipeline audit sink backed by the canonical audit log store.
     *
     * @param serverRoot server root directory
     * @param clock deterministic clock used for event timestamps
     * @return pipeline audit sink
     */
    public static PipelineAuditSink regulated(final Path serverRoot, final Clock clock) {
        final AuditLogConfiguration configuration = AuditLogConfiguration.regulated(
                Objects.requireNonNull(serverRoot, "serverRoot"),
                Objects.requireNonNull(clock, "clock"));
        final AuditLogStore store = AuditLogStoreRegistry.openShared(configuration);
        final AuditEventProducer producer = new AuditEventProducer(configuration.redactionProfile(), clock);
        return event -> store.append(producer.pipelineChange(
                AuditContext.fixed("req-t9-pipeline-admin", "corr-t9-pipeline-admin"),
                event.actorSubjectId(),
                event.pipelineId(),
                event.version(),
                event.operation().name(),
                outcome(event),
                event.reasonCode(),
                descriptorFingerprint(event),
                event.payload()));
    }

    private static AuditOutcome outcome(final PipelineAuditEvent event) {
        return switch (event.outcome()) {
            case "SUCCESS" -> AuditOutcome.SUCCESS;
            case "DENIED", "DENY" -> AuditOutcome.DENY;
            case "DISABLED" -> AuditOutcome.DISABLED;
            case "BEST_EFFORT_FAILURE" -> AuditOutcome.BEST_EFFORT_FAILURE;
            default -> AuditOutcome.FAILURE;
        };
    }

    private static String descriptorFingerprint(final PipelineAuditEvent event) {
        final String value = event.payload().get("descriptorFingerprint");
        return value == null ? EMPTY_DESCRIPTOR_FINGERPRINT : value;
    }
}

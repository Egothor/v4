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
import java.util.Objects;
import org.egothor.server.internal.pipeline.PipelineDescriptor;
import org.egothor.server.internal.pipeline.PipelineSnapshotDescriptor;

/**
 * Index-local copy of one materialized T9 pipeline snapshot.
 *
 * @param snapshotId local snapshot id
 * @param sourceTemplateId global template id
 * @param sourceTemplateVersion global template version
 * @param sourceTemplateFingerprint source template fingerprint
 * @param snapshotFingerprint local snapshot fingerprint
 * @param analyzerId public analyzer identity selected by the snapshot
 * @param descriptor complete code-free pipeline descriptor required for restart reconstruction
 * @param createdAt creation time
 * @param modifiedFromTemplate whether local snapshot diverged from source template
 */
record IndexPipelineSnapshotRecord(
        String snapshotId,
        String sourceTemplateId,
        int sourceTemplateVersion,
        String sourceTemplateFingerprint,
        String snapshotFingerprint,
        String analyzerId,
        PipelineDescriptor descriptor,
        Instant createdAt,
        boolean modifiedFromTemplate) {

    IndexPipelineSnapshotRecord {
        snapshotId = IndexValidation.validateMachineId(snapshotId, "snapshotId");
        sourceTemplateId = IndexValidation.validateMachineId(sourceTemplateId, "sourceTemplateId");
        sourceTemplateVersion = IndexValidation.validatePositiveInt(sourceTemplateVersion, "sourceTemplateVersion");
        sourceTemplateFingerprint = IndexValidation.validateReference(
                sourceTemplateFingerprint,
                "sourceTemplateFingerprint");
        snapshotFingerprint = IndexValidation.validateReference(snapshotFingerprint, "snapshotFingerprint");
        analyzerId = IndexValidation.validateReference(analyzerId, "analyzerId");
        descriptor = Objects.requireNonNull(descriptor, "descriptor");
        if (!descriptor.analyzerId().equals(analyzerId)) {
            throw new IndexLifecycleException("Pipeline snapshot analyzer id does not match descriptor.");
        }
        if (!descriptor.fingerprint().value().equals(snapshotFingerprint)) {
            throw new IndexLifecycleException("Pipeline snapshot fingerprint does not match descriptor.");
        }
        createdAt = IndexValidation.validateInstant(createdAt, "createdAt");
    }

    static IndexPipelineSnapshotRecord from(final String snapshotId, final PipelineSnapshotDescriptor snapshot) {
        return new IndexPipelineSnapshotRecord(
                snapshotId,
                snapshot.origin().sourceTemplateId(),
                snapshot.origin().sourceTemplateVersion(),
                snapshot.origin().sourceTemplateFingerprint().value(),
                snapshot.snapshotFingerprint().value(),
                snapshot.descriptor().analyzerId(),
                snapshot.descriptor(),
                snapshot.origin().createdAt(),
                snapshot.origin().modifiedFromTemplate());
    }
}

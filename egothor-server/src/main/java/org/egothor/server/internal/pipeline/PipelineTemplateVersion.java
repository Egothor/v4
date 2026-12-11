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
import java.util.Objects;

/**
 * Immutable version of a global pipeline template.
 *
 * @param version positive monotonic template version
 * @param state lifecycle state
 * @param descriptor code-free analyzer descriptor
 * @param descriptorFingerprint fingerprint over the persisted descriptor fields
 * @param createdAt creation timestamp
 * @param updatedAt last update timestamp
 */
record PipelineTemplateVersion(
        int version,
        PipelineTemplateState state,
        PipelineDescriptor descriptor,
        PipelineDescriptorFingerprint descriptorFingerprint,
        Instant createdAt,
        Instant updatedAt) {

    PipelineTemplateVersion {
        version = PipelineValidation.validatePositiveVersion(version, "version");
        state = Objects.requireNonNull(state, "state");
        descriptor = Objects.requireNonNull(descriptor, "descriptor");
        descriptorFingerprint = Objects.requireNonNull(descriptorFingerprint, "descriptorFingerprint");
        if (!descriptor.fingerprint().equals(descriptorFingerprint)) {
            throw new PipelineRegistryFormatException("descriptorFingerprint does not match descriptor content.");
        }
        createdAt = Objects.requireNonNull(createdAt, "createdAt");
        updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
        if (updatedAt.isBefore(createdAt)) {
            throw new PipelineRegistryFormatException("updatedAt must not be before createdAt.");
        }
    }

    static PipelineTemplateVersion draft(final int version, final PipelineDescriptor descriptor, final Instant now) {
        return new PipelineTemplateVersion(
                version,
                PipelineTemplateState.DRAFT,
                descriptor,
                descriptor.fingerprint(),
                now,
                now);
    }

    PipelineTemplateVersion withDescriptor(final PipelineDescriptor nextDescriptor, final Instant now) {
        if (state != PipelineTemplateState.DRAFT) {
            throw new PipelineRegistryFormatException("Only DRAFT pipeline versions can be edited.");
        }
        return new PipelineTemplateVersion(
                version,
                state,
                nextDescriptor,
                nextDescriptor.fingerprint(),
                createdAt,
                now);
    }

    PipelineTemplateVersion withState(final PipelineTemplateState nextState, final Instant now) {
        return new PipelineTemplateVersion(version, nextState, descriptor, descriptorFingerprint, createdAt, now);
    }

    @Override
    public String toString() {
        return "PipelineTemplateVersion[version=" + version
                + ",state=" + state
                + ",descriptorFingerprint=" + descriptorFingerprint + "]";
    }
}

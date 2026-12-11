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

import java.util.Objects;

/**
 * Detached descriptor intended for future T10 index-local pipeline binding.
 *
 * <p>T9 creates this value only as a clone of a global template. It does not attach the snapshot to
 * any index and does not mutate catalog index records.</p>
 *
 * @param descriptor copied pipeline descriptor
 * @param snapshotFingerprint fingerprint over the snapshot descriptor
 * @param origin source template origin
 */
public record PipelineSnapshotDescriptor(
        PipelineDescriptor descriptor,
        PipelineDescriptorFingerprint snapshotFingerprint,
        PipelineSnapshotOrigin origin) {

    /**
     * Creates a detached pipeline snapshot descriptor.
     *
     * @throws PipelineRegistryFormatException if the supplied snapshot fingerprint does not match
     *         the copied descriptor
     */
    public PipelineSnapshotDescriptor {
        descriptor = Objects.requireNonNull(descriptor, "descriptor");
        snapshotFingerprint = Objects.requireNonNull(snapshotFingerprint, "snapshotFingerprint");
        if (!descriptor.fingerprint().equals(snapshotFingerprint)) {
            throw new PipelineRegistryFormatException("snapshotFingerprint does not match descriptor content.");
        }
        origin = Objects.requireNonNull(origin, "origin");
    }

    @Override
    public String toString() {
        return "PipelineSnapshotDescriptor[snapshotFingerprint=" + snapshotFingerprint
                + ",sourceTemplateId=" + origin.sourceTemplateId()
                + ",sourceTemplateVersion=" + origin.sourceTemplateVersion() + "]";
    }
}

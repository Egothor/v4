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

package org.egothor.kernel.api.manifest;

import java.util.List;
import java.util.Objects;

/**
 * Immutable plan describing a logical manifest publication.
 *
 * <p>The plan is a control-plane descriptor. Implementations are responsible for validating barrel
 * files, fsyncing required artifacts, atomically publishing the new manifest, and treating physical
 * cleanup as best-effort maintenance after logical commit.
 *
 * @param baseGeneration generation on which the plan was prepared
 * @param targetGeneration generation to publish
 * @param activeBarrels active barrel descriptors for the target manifest
 */
public record ManifestCommitPlan(ManifestGeneration baseGeneration, ManifestGeneration targetGeneration,
                                 List<BarrelDescriptor> activeBarrels) {

    /**
     * Creates a validated manifest commit plan.
     */
    public ManifestCommitPlan {
        baseGeneration = Objects.requireNonNull(baseGeneration, "baseGeneration");
        targetGeneration = Objects.requireNonNull(targetGeneration, "targetGeneration");
        if (targetGeneration.value() <= baseGeneration.value()) {
            throw new IllegalArgumentException("targetGeneration must be greater than baseGeneration.");
        }
        Objects.requireNonNull(activeBarrels, "activeBarrels");
        for (int index = 0; index < activeBarrels.size(); index++) {
            Objects.requireNonNull(activeBarrels.get(index), "activeBarrels[" + index + "]");
        }
        activeBarrels = List.copyOf(activeBarrels);
    }
}

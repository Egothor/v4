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

package org.egothor.kernel.api.dynamization;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Plan operation that merges multiple source barrels into one new target barrel.
 *
 * <p>The source list is defensively copied and must contain at least two unique non-negative
 * identifiers. The target barrel id must be new and therefore must not be present among the
 * sources. The operation is immutable and thread-safe.
 *
 * @param sourceBarrelIds source barrel identifiers that must be merged
 * @param targetBarrelId identifier of the newly produced barrel
 */
public record MergeBarrels(List<Long> sourceBarrelIds, long targetBarrelId) implements ReorganizationOperation {

    /**
     * Creates a validated immutable merge operation.
     */
    public MergeBarrels {
        Objects.requireNonNull(sourceBarrelIds, "sourceBarrelIds");
        if (sourceBarrelIds.size() < 2) {
            throw new IllegalArgumentException("sourceBarrelIds must contain at least two barrels for merge.");
        }
        Set<Long> uniqueSourceIds = new HashSet<>(sourceBarrelIds.size() * 2);
        for (int index = 0; index < sourceBarrelIds.size(); index++) {
            long sourceBarrelId = Objects.requireNonNull(sourceBarrelIds.get(index), "sourceBarrelIds[" + index + "]");
            if (sourceBarrelId < 0L) {
                throw new IllegalArgumentException("sourceBarrelIds[" + index + "] must be non-negative: "
                        + sourceBarrelId);
            }
            if (!uniqueSourceIds.add(sourceBarrelId)) {
                throw new IllegalArgumentException("sourceBarrelIds contains duplicate barrel id: " + sourceBarrelId);
            }
        }
        if (targetBarrelId < 0L) {
            throw new IllegalArgumentException("targetBarrelId must be non-negative: " + targetBarrelId);
        }
        if (uniqueSourceIds.contains(targetBarrelId)) {
            throw new IllegalArgumentException("targetBarrelId must not be one of sourceBarrelIds: " + targetBarrelId);
        }
        sourceBarrelIds = List.copyOf(sourceBarrelIds);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public long primarySourceBarrelId() {
        return sourceBarrelIds.get(0);
    }
}

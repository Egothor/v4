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

package org.egothor.kernel.resident.internal.persistence;

import java.util.List;
import java.util.Objects;

/**
 * Reopened persistent manifest state prepared for later resident facade integration.
 *
 * <p>This record is public only for same-module use by the root resident facade package. The
 * package is not exported, so the record is not a supported downstream API. The active manifest is
 * selected exclusively through {@code CURRENT}; this state never represents a highest-generation
 * directory scan or fallback manifest.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe if the contained
 * encoded posting indexes and liveDocs views are treated as immutable, as required by the resident
 * persistence readers.</p>
 *
 * @param manifestGeneration active manifest generation named by {@code CURRENT}
 * @param baseGeneration active manifest base generation
 * @param nextBarrelId next persistent barrel id recorded by the active manifest
 * @param activeBarrels immutable list of reopened active barrels sorted by barrel id
 */
public record ResidentPersistentFacadeState(
        long manifestGeneration,
        long baseGeneration,
        long nextBarrelId,
        List<ResidentPersistentFacadeBarrel> activeBarrels) {

    /**
     * Creates a validated facade bridge state.
     *
     * @throws NullPointerException if {@code activeBarrels} is {@code null}
     * @throws IllegalArgumentException if generation or ordering metadata is invalid
     */
    public ResidentPersistentFacadeState {
        ResidentPersistentFormat.validateNonNegativeId("manifestGeneration", manifestGeneration);
        if (baseGeneration < ResidentPersistentManifest.NO_BASE_GENERATION) {
            throw new IllegalArgumentException("baseGeneration must be -1 or non-negative: " + baseGeneration);
        }
        ResidentPersistentFormat.validateNonNegativeId("nextBarrelId", nextBarrelId);
        Objects.requireNonNull(activeBarrels, "activeBarrels");
        long previousBarrelId = -1L;
        for (int index = 0; index < activeBarrels.size(); index++) {
            final ResidentPersistentFacadeBarrel barrel =
                    Objects.requireNonNull(activeBarrels.get(index), "activeBarrels[" + index + "]");
            if (barrel.barrelId() <= previousBarrelId) {
                throw new IllegalArgumentException("activeBarrels must be sorted by strictly increasing barrel id.");
            }
            previousBarrelId = barrel.barrelId();
        }
        activeBarrels = List.copyOf(activeBarrels);
    }
}

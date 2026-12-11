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
 * Immutable parsed persistent manifest payload consumed by reopen and publication planning.
 * <p>
 * The manifest contains base-generation chaining, next barrel identifier, stable barrel entries, and
 * compatibility metadata used to guard unsafe upgrades.
 * </p>
 *
 * @param manifestGeneration manifest generation identifier
 * @param baseGeneration base generation this manifest supersedes, or {@code -1} for seed
 * @param nextBarrelId next allocated barrel identifier
 * @param entries active barrel metadata entries in deterministic order
 * @param compatibility recorded compatibility policy and schema fingerprints
 */
record ResidentPersistentManifest(
        long manifestGeneration,
        long baseGeneration,
        long nextBarrelId,
        List<ResidentPersistentManifestEntry> entries,
        ResidentPersistentManifestCompatibility compatibility) {

    static final long NO_BASE_GENERATION = -1L;

    /**
     * Creates a manifest with compatibility inferred as absent.
     *
     * <p>Useful for legacy readers where compatibility metadata is not yet materialized.</p>
     *
     * @param manifestGeneration manifest generation value
     * @param baseGeneration base generation or {@code -1} for seed
     * @param nextBarrelId next barrel identifier
     * @param entries active barrel entries
     */
    ResidentPersistentManifest(
            final long manifestGeneration,
            final long baseGeneration,
            final long nextBarrelId,
            final List<ResidentPersistentManifestEntry> entries) {
        this(
                manifestGeneration,
                baseGeneration,
                nextBarrelId,
                entries,
                ResidentPersistentManifestCompatibility.absent());
    }

    /**
     * Validates a manifest descriptor for reopen and publication.
     *
     * @param manifestGeneration generation number of the manifest record
     * @param baseGeneration chained predecessor generation
     * @param nextBarrelId next barrel identifier value
     * @param entries ordered active barrel entries
     * @param compatibility compatibility metadata carried by the manifest
     */
    ResidentPersistentManifest {
        ResidentPersistentFormat.validateNonNegativeId("manifestGeneration", manifestGeneration);
        if (baseGeneration < NO_BASE_GENERATION) {
            throw new IllegalArgumentException("baseGeneration must be -1 or non-negative: " + baseGeneration);
        }
        if (baseGeneration >= manifestGeneration && baseGeneration != NO_BASE_GENERATION) {
            throw new IllegalArgumentException("baseGeneration must be lower than manifestGeneration.");
        }
        ResidentPersistentFormat.validateManifestEntries(manifestGeneration, nextBarrelId,
                Objects.requireNonNull(entries, "entries"));
        entries = List.copyOf(entries);
        compatibility = Objects.requireNonNull(compatibility, "compatibility");
    }
}

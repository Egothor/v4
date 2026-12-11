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

import java.util.Objects;

/**
 * Immutable publication profile that drives all persistent manifest publishing I/O paths.
 * <p>
 * The policy values are intentionally small and explicit so that durable publication behavior
 * is reproducible across replays and diagnosable from snapshot metadata.
 * </p>
 *
 * @param profileName logical profile identifier for diagnostics and test selection
 * @param strategy publication algorithm for durable state transitions
 * @param requireAtomicMove whether publication must use an atomic rename-like move for target files
 * @param fileForceMode whether to force file durability for published artifacts
 * @param directorySyncMode whether to force parent-directory metadata durability
 * @param writerLockMode whether writer lock acquisition is required at publication time
 */
record ResidentManifestPublicationPolicy(
        String profileName,
        ResidentManifestPublicationStrategy strategy,
        boolean requireAtomicMove,
        ResidentFileForceMode fileForceMode,
        ResidentDirectorySyncMode directorySyncMode,
        ResidentWriterLockMode writerLockMode) {

    static final ResidentManifestPublicationPolicy DEFAULT_ROBUST = new ResidentManifestPublicationPolicy(
            "DEFAULT_ROBUST",
            ResidentManifestPublicationStrategy.GENERATION_POINTER,
            true,
            ResidentFileForceMode.REQUIRED,
            ResidentDirectorySyncMode.BEST_EFFORT,
            ResidentWriterLockMode.REQUIRED);

    static final ResidentManifestPublicationPolicy UNIX_LOCAL_STRICT = new ResidentManifestPublicationPolicy(
            "UNIX_LOCAL_STRICT",
            ResidentManifestPublicationStrategy.GENERATION_POINTER,
            true,
            ResidentFileForceMode.REQUIRED,
            ResidentDirectorySyncMode.REQUIRED,
            ResidentWriterLockMode.REQUIRED);

    static final ResidentManifestPublicationPolicy WINDOWS_LOCAL_STRICT = new ResidentManifestPublicationPolicy(
            "WINDOWS_LOCAL_STRICT",
            ResidentManifestPublicationStrategy.GENERATION_POINTER,
            true,
            ResidentFileForceMode.REQUIRED,
            ResidentDirectorySyncMode.BEST_EFFORT,
            ResidentWriterLockMode.REQUIRED);

    static final ResidentManifestPublicationPolicy HOBBY_SINGLE_WRITER = new ResidentManifestPublicationPolicy(
            "HOBBY_SINGLE_WRITER",
            ResidentManifestPublicationStrategy.GENERATION_POINTER,
            true,
            ResidentFileForceMode.REQUIRED,
            ResidentDirectorySyncMode.BEST_EFFORT,
            ResidentWriterLockMode.BEST_EFFORT);

    static final ResidentManifestPublicationPolicy NETWORK_CONSERVATIVE = new ResidentManifestPublicationPolicy(
            "NETWORK_CONSERVATIVE",
            ResidentManifestPublicationStrategy.GENERATION_POINTER,
            true,
            ResidentFileForceMode.REQUIRED,
            ResidentDirectorySyncMode.REQUIRED,
            ResidentWriterLockMode.REQUIRED);

    /**
     * Creates a validated publication policy profile.
     *
     * <p>All input policy components are normalized and validated so higher layers cannot observe a
     * partially specified durable publication profile.</p>
     *
     * @param profileName human-readable profile identifier used in diagnostics
     * @param strategy publication strategy selector
     * @param requireAtomicMove whether publication uses atomic move/replace
     * @param fileForceMode durability mode for generated files
     * @param directorySyncMode durability mode for containing directory
     * @param writerLockMode publication lock contract required at publish/reopen boundaries
     */
    ResidentManifestPublicationPolicy {
        Objects.requireNonNull(profileName, "profileName");
        Objects.requireNonNull(strategy, "strategy");
        Objects.requireNonNull(fileForceMode, "fileForceMode");
        Objects.requireNonNull(directorySyncMode, "directorySyncMode");
        Objects.requireNonNull(writerLockMode, "writerLockMode");
        if (profileName.isBlank()) {
            throw new IllegalArgumentException("profileName must not be blank.");
        }
        if (!requireAtomicMove) {
            throw new IllegalArgumentException("M4c generation-pointer publication requires atomic move.");
        }
        if (fileForceMode != ResidentFileForceMode.REQUIRED) {
            throw new IllegalArgumentException("M4c durable publication requires file force.");
        }
    }

    void validateImplemented() {
        if (this.strategy != ResidentManifestPublicationStrategy.GENERATION_POINTER) {
            throw new UnsupportedOperationException("Manifest publication strategy is not implemented in M4c: "
                    + this.strategy);
        }
    }
}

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

import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;

/**
 * Immutable descriptor for a validated persistent barrel and its posting index.
 * <p>
 * This bridge combines metadata identity (barrel id/generation), file reference integrity, and
 * reconstructed posting payload for query-time access.
 * </p>
 *
 * @param barrelId stable barrel identifier
 * @param barrelGeneration barrel generation
 * @param postingIndex validated posting index snapshot
 * @param fileReference validated persisted file descriptor
 * @param canonicalTermEvidence validated canonical term evidence descriptor
 * @param externalPositionsPresent whether the primary G5 layout contains POSITION_EXTERNAL pages
 */
record ResidentPersistentEncodedBarrel(
        long barrelId,
        long barrelGeneration,
        ResidentEncodedPostingIndex postingIndex,
        ResidentPersistentBarrelFileReference fileReference,
        ResidentPersistentCanonicalTermEvidence.ResidentPersistentCanonicalTermEvidenceDescriptor canonicalTermEvidence,
        boolean externalPositionsPresent) {

    ResidentPersistentEncodedBarrel(
            final long barrelId,
            final long barrelGeneration,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentBarrelFileReference fileReference,
            final ResidentPersistentCanonicalTermEvidence.ResidentPersistentCanonicalTermEvidenceDescriptor
                    canonicalTermEvidence) {
        this(barrelId, barrelGeneration, postingIndex, fileReference, canonicalTermEvidence, false);
    }

    /**
     * Creates a validated encoded barrel descriptor combining identity and posting state.
     *
     * <p>All components are normalized and cross-checked for generation, identity, and document-count
     * consistency at construction time.</p>
     *
     * @param barrelId physical barrel id
     * @param barrelGeneration barrel generation of the encoded file
     * @param postingIndex validated encoded posting index
     * @param fileReference validated on-disk metadata for the barrel
     * @param canonicalTermEvidence validated canonical term evidence descriptor
     */
    ResidentPersistentEncodedBarrel {
        ResidentPersistentFormat.validateNonNegativeId("barrelId", barrelId);
        ResidentPersistentFormat.validateNonNegativeId("barrelGeneration", barrelGeneration);
        if (postingIndex == null) {
            throw new NullPointerException("postingIndex");
        }
        if (fileReference == null) {
            throw new NullPointerException("fileReference");
        }
        if (canonicalTermEvidence == null) {
            throw new NullPointerException("canonicalTermEvidence");
        }
        if (fileReference.barrelId() != barrelId
                || fileReference.barrelGeneration() != barrelGeneration
                || fileReference.maxDoc() != postingIndex.maxDoc()) {
            throw new IllegalArgumentException("Barrel file reference must match reopened barrel metadata.");
        }
    }
}

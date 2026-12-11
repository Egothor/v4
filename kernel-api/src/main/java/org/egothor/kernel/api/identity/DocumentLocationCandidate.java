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

package org.egothor.kernel.api.identity;

import java.util.Objects;
import org.egothor.kernel.api.manifest.ManifestGeneration;
import org.egothor.kernel.api.term.TermHash;

/**
 * Snapshot-bound physical candidate produced by document-key mutation resolution.
 *
 * <p>This record is not a stable public document identifier. The {@code barrelId} and
 * {@code localDocId} identify a possible physical document location only within the manifest
 * generation carried by this candidate. Publication code must revalidate the manifest generation,
 * active barrel membership, live-document state, and key verification state before it marks
 * liveDocs or publishes a replacement generation.</p>
 *
 * <p>The physical location may become stale whenever another manifest generation is published.
 * Barrel rebuild, compaction, replacement, merge, split, or cleanup may remove the location or
 * assign a different {@code localDocId} to the same logical document. A candidate therefore must
 * never be stored externally as a durable document id and must never be used as a substitute for a
 * document key or optional logical global id.</p>
 *
 * <p>Verification and live-state fields are part of the public contract. A hash-only match is not
 * equivalent to canonical key verification under
 * {@link DocumentKeyCollisionPolicy#STRICT_COLLISION_CHECK}; a deleted or unknown live state does
 * not by itself authorize publication of a live-key mutation.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe. The record owns no
 * native, mapped, or closeable resource and performs no I/O.</p>
 *
 * @param manifestGeneration manifest generation observed by the resolver
 * @param barrelId non-negative barrel identifier in the observed snapshot
 * @param localDocId non-negative barrel-local document id in the observed snapshot
 * @param keyHash requested or matched document-key hash
 * @param verificationState key verification state for the candidate
 * @param liveState live-document state observed by the resolver
 */
public record DocumentLocationCandidate(
        ManifestGeneration manifestGeneration,
        long barrelId,
        int localDocId,
        TermHash keyHash,
        DocumentLocationVerificationState verificationState,
        DocumentLocationLiveState liveState) {

    /**
     * Creates a validated document location candidate.
     *
     * <p>The constructor validates only public structural invariants. It does not prove that the
     * barrel is still active, that {@code localDocId} is within a particular barrel's current
     * bounds, or that the candidate remains live at publication time.</p>
     *
     * @throws NullPointerException if a required reference component is {@code null}
     * @throws IllegalArgumentException if {@code barrelId} or {@code localDocId} is negative
     */
    public DocumentLocationCandidate {
        manifestGeneration = Objects.requireNonNull(manifestGeneration, "manifestGeneration");
        if (barrelId < 0L) {
            throw new IllegalArgumentException("barrelId must be non-negative: " + barrelId);
        }
        if (localDocId < 0) {
            throw new IllegalArgumentException("localDocId must be non-negative: " + localDocId);
        }
        keyHash = Objects.requireNonNull(keyHash, "keyHash");
        verificationState = Objects.requireNonNull(verificationState, "verificationState");
        liveState = Objects.requireNonNull(liveState, "liveState");
    }

    /**
     * Returns whether this candidate is stale for the supplied expected generation.
     *
     * <p>The check compares only manifest generations. Callers must still validate active barrel
     * membership, local document bounds, liveDocs, and key verification according to the mutation
     * being published.</p>
     *
     * @param expectedGeneration manifest generation expected by publication validation
     * @return {@code true} if the candidate belongs to a different generation
     * @throws NullPointerException if {@code expectedGeneration} is {@code null}
     */
    public boolean isStaleFor(final ManifestGeneration expectedGeneration) {
        Objects.requireNonNull(expectedGeneration, "expectedGeneration");
        return !this.manifestGeneration.equals(expectedGeneration);
    }
}

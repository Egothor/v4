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

import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.manifest.ManifestGeneration;

/**
 * Immutable result of resolving a document-key mutation against one manifest snapshot.
 *
 * <p>The result is a plan artifact, not a commit. It does not mutate manifests, barrels,
 * liveDocs, postings, or persistent files. Publication code must validate candidates again against
 * the generation it is about to publish from, because any candidate can become stale when a newer
 * manifest generation is published.</p>
 *
 * <p>Status and candidates have distinct roles. A missing key is reported with
 * {@link DocumentMutationResolutionStatus#MISSING_KEY} and normally has no live candidates. A
 * deleted candidate may be retained for diagnostics or stale-plan rejection, but it does not
 * satisfy a live-key mutation. Duplicate live candidates are accepted only when the configured
 * {@link DocumentKeyUniquenessPolicy} and mutation operation permit them. Hash collisions and
 * unavailable strict collision verification must be reported explicitly and must not be converted
 * into a successful hash-only match.</p>
 *
 * <p>The candidate list is defensively copied. Its size is bounded by the resolver profile that
 * produced the result; exceeding that bound should be represented by
 * {@link DocumentMutationResolutionStatus#TOO_MANY_CANDIDATES}. A large candidate bound can cause
 * proportional memory allocation and publication-time validation work, especially for exact-keyword
 * fallback that fans out across active barrels.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe. This record owns no
 * I/O resource and performs no background work.</p>
 *
 * @param status resolution outcome
 * @param candidates immutable snapshot-bound physical candidates; candidates are not stable public
 *        document identifiers
 * @param diagnostics immutable resolver diagnostics
 */
public record DocumentMutationResolution(
        DocumentMutationResolutionStatus status,
        List<DocumentLocationCandidate> candidates,
        DocumentMutationResolverDiagnostics diagnostics) {

    /**
     * Creates a validated mutation resolution result.
     *
     * <p>The supplied candidate list is copied with {@code List.copyOf}. Later caller changes
     * to the original list are not reflected in this result.</p>
     *
     * @throws NullPointerException if a required component or candidate is {@code null}
     */
    public DocumentMutationResolution {
        status = Objects.requireNonNull(status, "status");
        Objects.requireNonNull(candidates, "candidates");
        for (int index = 0; index < candidates.size(); index++) {
            Objects.requireNonNull(candidates.get(index), "candidates[" + index + "]");
        }
        candidates = List.copyOf(candidates);
        diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
    }

    /**
     * Returns the validation status for using these candidates with the expected manifest.
     *
     * <p>The method validates B1 candidate lifetime, live-state evidence, and key-verification
     * evidence. It does not check active barrel membership or persistent liveDocs contents, which
     * must be performed by the implementation immediately before publication. The method does not
     * mutate this result and performs a linear scan over the materialized candidate list.</p>
     *
     * @param expectedGeneration manifest generation expected by publication validation
     * @return a rejection status for stale, deleted, unknown-live, unverified, or collision-unsafe
     *         candidates, or this result's current status when no B1 validation rejection is found
     * @throws NullPointerException if {@code expectedGeneration} is {@code null}
     */
    public DocumentMutationResolutionStatus publicationValidationStatus(
            final ManifestGeneration expectedGeneration) {
        Objects.requireNonNull(expectedGeneration, "expectedGeneration");
        for (final DocumentLocationCandidate candidate : this.candidates) {
            if (candidate.isStaleFor(expectedGeneration)) {
                return DocumentMutationResolutionStatus.STALE_CANDIDATE;
            }
            if (candidate.liveState() == DocumentLocationLiveState.DELETED) {
                return DocumentMutationResolutionStatus.DELETED_CANDIDATE;
            }
            if (candidate.liveState() != DocumentLocationLiveState.LIVE) {
                return DocumentMutationResolutionStatus.UNVERIFIED_CANDIDATE;
            }
            if (candidate.verificationState() == DocumentLocationVerificationState.HASH_COLLISION_REJECTED) {
                return DocumentMutationResolutionStatus.HASH_COLLISION_REJECTED;
            }
            if (candidate.verificationState() == DocumentLocationVerificationState.UNVERIFIED) {
                return DocumentMutationResolutionStatus.UNVERIFIED_CANDIDATE;
            }
            if (this.diagnostics.collisionPolicy() == DocumentKeyCollisionPolicy.STRICT_COLLISION_CHECK
                    && candidate.verificationState()
                            != DocumentLocationVerificationState.CANONICAL_KEY_VERIFIED) {
                return DocumentMutationResolutionStatus.HASH_COLLISION_REJECTED;
            }
        }
        return this.status;
    }
}

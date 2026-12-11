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

/**
 * Summarizes the outcome of resolving a document-key mutation plan.
 *
 * <p>Status values describe planning outcomes for one manifest snapshot. They are not commit
 * results and do not imply that a later publication may skip generation, liveDocs, active-barrel,
 * or key-verification checks.</p>
 *
 * <p>Enum constants are immutable and thread-safe.</p>
 */
public enum DocumentMutationResolutionStatus {

    /**
     * No live candidate was found for the requested key.
     *
     * <p>The key may be absent, all matching candidates may be deleted, or the configured resolver
     * strategy may have no compatible evidence in the observed snapshot.</p>
     */
    MISSING_KEY,

    /**
     * Exactly one live candidate was found.
     *
     * <p>The candidate remains snapshot-bound and must be revalidated before publication.</p>
     */
    UNIQUE_HIT,

    /**
     * More than one live candidate was found and duplicate handling permits the operation.
     *
     * <p>This status is normally useful for delete-all planning under
     * {@link DocumentKeyUniquenessPolicy#ALLOW_DUPLICATES}. It does not define update replacement
     * semantics for multiple existing documents.</p>
     */
    DUPLICATE_HIT,

    /**
     * Duplicate live candidates were found where the configured policy requires uniqueness.
     */
    DUPLICATE_KEY_REJECTED,

    /**
     * A hash collision was detected or strict collision verification could not be satisfied.
     *
     * <p>Resolvers must use this status when the configured collision policy requires canonical
     * verification and only a hash match is available.</p>
     */
    HASH_COLLISION_REJECTED,

    /**
     * Candidate validation detected a manifest generation mismatch.
     *
     * <p>A stale candidate is not a stable public document id and must not be used for mutation
     * publication.</p>
     */
    STALE_CANDIDATE,

    /**
     * Candidate validation found a deleted candidate where a live candidate is required.
     */
    DELETED_CANDIDATE,

    /**
     * Candidate validation found missing live-state or key-verification evidence.
     *
     * <p>Publication validation must fail closed when a candidate's live state is unknown, when a
     * candidate was not verified against the requested key, or when the resolver cannot satisfy the
     * configured collision policy.</p>
     */
    UNVERIFIED_CANDIDATE,

    /**
     * The requested strategy is unsupported by the opened kernel or current beta slice.
     *
     * <p>Callers may configure an explicit fallback strategy to handle this condition. The kernel
     * must not silently select exact-keyword fallback unless the profile permits it.</p>
     */
    UNSUPPORTED_STRATEGY,

    /**
     * The configured strategy chain exceeded the bounded candidate materialization policy.
     *
     * <p>This status prevents unbounded allocation and unbounded publication-time validation work
     * for high-duplicate or broad fallback results.</p>
     */
    TOO_MANY_CANDIDATES
}

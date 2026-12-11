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
 * Configuration for explicit exact-keyword fallback resolution.
 *
 * <p>The fallback maps a {@link DocumentKey#keyHash()} to an exact
 * {@link org.egothor.kernel.api.term.FieldTermKey} by pairing the hash with the configured field
 * id. The kernel does not derive or inject a synthetic token from this type. The caller is
 * responsible for ensuring that ordinary indexing emitted compatible exact-keyword evidence when
 * this fallback is selected.</p>
 *
 * <p>Exact-keyword fallback is query-style fan-out over active barrels. It must not require a
 * persistent term lexicon, does not create a document-key index, and does not imply a tanker-level
 * global routing map. Candidate materialization remains bounded by
 * {@link DocumentMutationResolverProfile#maxCandidateCount()}.</p>
 *
 * <p>When {@code canonicalKeyVerificationAvailable} is {@code false}, fallback candidates can be
 * hash matches only. Such a configuration is incompatible with
 * {@link DocumentKeyCollisionPolicy#STRICT_COLLISION_CHECK}, because a resolver cannot prove that
 * a matching 128-bit hash belongs to the requested canonical key.</p>
 *
 * <p>Instances are immutable and thread-safe.</p>
 *
 * @param fieldId non-negative field id used by exact-keyword fallback
 * @param canonicalKeyVerificationAvailable whether fallback candidates can be verified against
 *        canonical key bytes independently from the hash match
 */
public record DocumentMutationExactKeywordFallback(
        int fieldId,
        boolean canonicalKeyVerificationAvailable) {

    /**
     * Creates a validated exact-keyword fallback configuration.
     *
     * <p>The constructor performs no schema lookup and does not verify that {@code fieldId}
     * supports exact-keyword search. Open-time or resolver-time validation is responsible for
     * rejecting incompatible resident configurations.</p>
     *
     * @throws IllegalArgumentException if {@code fieldId} is negative
     */
    public DocumentMutationExactKeywordFallback {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
    }
}

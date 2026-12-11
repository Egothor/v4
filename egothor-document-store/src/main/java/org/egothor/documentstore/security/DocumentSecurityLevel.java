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

package org.egothor.documentstore.security;

/**
 * Resolved security level evidence for one ordered confidentiality or integrity axis.
 *
 * <p>The shared policy boundary deliberately accepts resolved level references and numeric ranks
 * instead of owning a global registry. Existing authority registries, Kappa stored labels, and
 * future document-server operation contexts can therefore supply explicit immutable evidence while
 * the evaluator applies one common dominance rule. A level with {@link #resolved()} equal to
 * {@code false} represents missing, inactive, unknown, or unsupported evidence and is denied by
 * regulated policy evaluation.</p>
 *
 * @param levelId bounded level reference used for diagnostics and equality
 * @param rank non-negative dominance rank
 * @param resolved whether the authority registry accepted the level reference as active evidence
 */
public record DocumentSecurityLevel(String levelId, int rank, boolean resolved) {

    /**
     * Creates validated level evidence.
     */
    public DocumentSecurityLevel {
        levelId = DocumentSecurityValidation.validateReference(levelId, "levelId");
        rank = DocumentSecurityValidation.validateNonNegativeRank(rank, "rank");
    }

    /**
     * Creates active resolved level evidence.
     *
     * @param levelId bounded level reference
     * @param rank non-negative dominance rank
     * @return resolved level evidence
     */
    public static DocumentSecurityLevel resolved(final String levelId, final int rank) {
        return new DocumentSecurityLevel(levelId, rank, true);
    }

    /**
     * Creates unresolved fail-closed level evidence.
     *
     * @param levelId bounded level reference that failed authority resolution
     * @return unresolved level evidence with rank {@code 0}
     */
    public static DocumentSecurityLevel unresolved(final String levelId) {
        return new DocumentSecurityLevel(levelId, 0, false);
    }

    /**
     * Returns whether this level dominates another level on the same axis.
     *
     * @param other level to compare
     * @return {@code true} when both levels are resolved and this rank is at least the other rank
     */
    public boolean dominates(final DocumentSecurityLevel other) {
        return resolved && other.resolved && rank >= other.rank;
    }

    /**
     * Returns whether this level has the same resolved rank as another level on the same axis.
     *
     * @param other level to compare
     * @return {@code true} when both levels are resolved and ranks are equal
     */
    public boolean sameRank(final DocumentSecurityLevel other) {
        return resolved && other.resolved && rank == other.rank;
    }
}

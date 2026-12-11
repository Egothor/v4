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

package org.egothor.kernel.resident.internal.posting;

import java.util.Objects;

/**
 * Result of an internal posting-evidence compaction or merge.
 *
 * <p>A result without a replacement represents the zero-live case. M5a does not publish or retire
 * barrels; a later replacement-publication phase decides how to apply this result to a manifest.</p>
 */
final class ResidentPostingEvidenceMergeResult {

    private static final ResidentPostingEvidenceMergeResult NO_REPLACEMENT =
            new ResidentPostingEvidenceMergeResult(null, 0);

    private final ResidentEncodedPostingIndex replacementIndex;
    private final int targetMaxDoc;

    /**
     * @param replacementIndex encoded replacement index for merged terms, or {@code null} if no replacement is needed
     * @param targetMaxDoc total target live-doc count represented by the replacement evidence
     */
    private ResidentPostingEvidenceMergeResult(
            final ResidentEncodedPostingIndex replacementIndex,
            final int targetMaxDoc) {
        this.replacementIndex = replacementIndex;
        this.targetMaxDoc = targetMaxDoc;
    }

    static ResidentPostingEvidenceMergeResult noReplacement() {
        return NO_REPLACEMENT;
    }

    static ResidentPostingEvidenceMergeResult replacement(final ResidentEncodedPostingIndex replacementIndex) {
        Objects.requireNonNull(replacementIndex, "replacementIndex");
        return new ResidentPostingEvidenceMergeResult(replacementIndex, replacementIndex.maxDoc());
    }

    boolean hasReplacement() {
        return this.replacementIndex != null;
    }

    ResidentEncodedPostingIndex replacementIndex() {
        if (this.replacementIndex == null) {
            throw new IllegalStateException("Posting evidence merge result has no replacement index.");
        }
        return this.replacementIndex;
    }

    int targetMaxDoc() {
        return this.targetMaxDoc;
    }
}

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

package org.egothor.server.internal.search;

/**
 * Bounded result-shaping policy for the internal search service.
 *
 * @param returnDocumentKeyMarker whether a redacted document-key-present marker may be returned;
 *        at least one of {@code returnDocumentKeyMarker} and {@code returnMetadata} must be
 *        {@code true}
 * @param returnMetadata whether public kernel metadata may be returned after size checks; at least
 *        one of {@code returnDocumentKeyMarker} and {@code returnMetadata} must be {@code true}
 * @param scorePolicy score disclosure policy
 * @param hitCountKind hit-count disclosure mode
 * @param hitCountCap maximum reported count when count capping is selected
 */
public record ServerSearchResultPolicy(
        boolean returnDocumentKeyMarker,
        boolean returnMetadata,
        ServerSearchScorePolicy scorePolicy,
        ServerSearchHitCountKind hitCountKind,
        long hitCountCap) {

    /**
     * Creates a validated result policy.
     *
     * @throws IllegalArgumentException if the policy would produce hits without a key marker or
     *         metadata surface
     */
    public ServerSearchResultPolicy {
        scorePolicy = java.util.Objects.requireNonNull(scorePolicy, "scorePolicy");
        hitCountKind = java.util.Objects.requireNonNull(hitCountKind, "hitCountKind");
        if (!returnDocumentKeyMarker && !returnMetadata) {
            throw new IllegalArgumentException("Search result policy must return a key marker or metadata.");
        }
        if (hitCountCap < 0L) {
            throw new IllegalArgumentException("hitCountCap must be non-negative.");
        }
    }

    /**
     * Returns the default internal policy: metadata and plain decimal scores, with neutral
     * kernel-reported hit counts.
     *
     * @return default result policy
     */
    public static ServerSearchResultPolicy defaults() {
        return new ServerSearchResultPolicy(
                false,
                true,
                ServerSearchScorePolicy.PLAIN_DECIMAL,
                ServerSearchHitCountKind.REPORTED,
                0L);
    }
}

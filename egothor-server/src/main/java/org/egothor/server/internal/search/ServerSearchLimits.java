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
 * Named T12 bounds applied before public kernel search execution.
 *
 * @param maxQueryStringBytes maximum UTF-8 bytes accepted for a query string
 * @param maxQueryNodeCount maximum public {@code Query} node count
 * @param maxQueryDepth maximum public {@code Query} tree depth
 * @param maxQueryBinaryBytes maximum visible public query byte-array payload bytes
 * @param maxFirstRankInclusive maximum accepted first rank
 * @param maxHits maximum accepted returned hit count
 * @param maxWindowEndRankInclusive maximum accepted inclusive end rank
 * @param maxReturnedHits maximum shaped hit count
 * @param maxMetadataBytesPerHit maximum metadata payload bytes returned for one hit
 * @param maxAuditPayloadValueBytes maximum audit payload value bytes
 * @param maxScoreStringLength maximum score string length
 */
public record ServerSearchLimits(
        int maxQueryStringBytes,
        int maxQueryNodeCount,
        int maxQueryDepth,
        int maxQueryBinaryBytes,
        int maxFirstRankInclusive,
        int maxHits,
        int maxWindowEndRankInclusive,
        int maxReturnedHits,
        int maxMetadataBytesPerHit,
        int maxAuditPayloadValueBytes,
        int maxScoreStringLength) {

    /**
     * Creates validated limits.
     */
    public ServerSearchLimits {
        requirePositive(maxQueryStringBytes, "maxQueryStringBytes");
        requirePositive(maxQueryNodeCount, "maxQueryNodeCount");
        requirePositive(maxQueryDepth, "maxQueryDepth");
        requirePositive(maxQueryBinaryBytes, "maxQueryBinaryBytes");
        requirePositive(maxFirstRankInclusive, "maxFirstRankInclusive");
        requirePositive(maxHits, "maxHits");
        requirePositive(maxWindowEndRankInclusive, "maxWindowEndRankInclusive");
        requirePositive(maxReturnedHits, "maxReturnedHits");
        requirePositive(maxMetadataBytesPerHit, "maxMetadataBytesPerHit");
        requirePositive(maxAuditPayloadValueBytes, "maxAuditPayloadValueBytes");
        requirePositive(maxScoreStringLength, "maxScoreStringLength");
        if (maxReturnedHits > maxHits) {
            throw new IllegalArgumentException("maxReturnedHits must not exceed maxHits.");
        }
    }

    /**
     * Returns conservative default T12 limits.
     *
     * @return default search limits
     */
    public static ServerSearchLimits defaults() {
        return new ServerSearchLimits(
                16_384,
                128,
                16,
                65_536,
                5_000,
                1_000,
                5_000,
                1_000,
                16_384,
                128,
                64);
    }

    private static void requirePositive(final int value, final String name) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive.");
        }
    }
}

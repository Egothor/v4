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

package org.egothor.kernel.api.dynamization;

/**
 * Immutable health metrics used by dynamization planning heuristics and economic cost models.
 *
 * <p>Instances are immutable and thread-safe. The values are strategy-neutral: a merge-oriented,
 * deletion-threshold, fill-ratio, hot/cold-tier, or economic strategy can consume the same snapshot
 * without gaining authority to mutate barrel files or manifests directly.
 *
 * @param barrelId unique non-negative barrel identifier
 * @param liveCount number of currently live documents
 * @param deletedCount number of logically deleted documents
 * @param deletedRatio deleted-document ratio in the inclusive interval {@code [0.0, 1.0]}
 * @param byteSize total non-negative on-disk byte size of barrel artifacts
 */
public record BarrelHealthSnapshot(long barrelId, int liveCount, int deletedCount, double deletedRatio, long byteSize) {

    /**
     * Creates a validated immutable barrel health snapshot.
     */
    public BarrelHealthSnapshot {
        if (barrelId < 0L) {
            throw new IllegalArgumentException("barrelId must be non-negative: " + barrelId);
        }
        if (liveCount < 0) {
            throw new IllegalArgumentException("liveCount must be non-negative: " + liveCount);
        }
        if (deletedCount < 0) {
            throw new IllegalArgumentException("deletedCount must be non-negative: " + deletedCount);
        }
        if (!Double.isFinite(deletedRatio) || deletedRatio < 0.0d || deletedRatio > 1.0d) {
            throw new IllegalArgumentException("deletedRatio must be finite and within [0.0, 1.0]: " + deletedRatio);
        }
        if (byteSize < 0L) {
            throw new IllegalArgumentException("byteSize must be non-negative: " + byteSize);
        }
    }

    /**
     * Returns the total number of live and logically deleted documents represented by this barrel.
     *
     * @return non-negative document count
     * @throws ArithmeticException if the sum exceeds {@link Integer#MAX_VALUE}
     */
    public int totalDocumentCount() {
        return Math.addExact(liveCount, deletedCount);
    }
}

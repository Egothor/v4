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

package org.egothor.kernel.api.live;

/**
 * Immutable delete-state metrics used by dynamization strategies.
 *
 * @param maxDoc addressable local document count
 * @param liveCount current live document count
 * @param deletedCount current deleted document count
 */
public record DeletedDocumentMetrics(int maxDoc, int liveCount, int deletedCount) {

    /**
     * Creates validated delete metrics.
     */
    public DeletedDocumentMetrics {
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        if (liveCount < 0) {
            throw new IllegalArgumentException("liveCount must be non-negative: " + liveCount);
        }
        if (deletedCount < 0) {
            throw new IllegalArgumentException("deletedCount must be non-negative: " + deletedCount);
        }
        if (liveCount + deletedCount > maxDoc) {
            throw new IllegalArgumentException("liveCount plus deletedCount must not exceed maxDoc.");
        }
    }

    /**
     * Returns the deleted-document ratio relative to {@link #maxDoc()}.
     *
     * @return finite ratio in {@code [0.0, 1.0]}; {@code 0.0} when {@code maxDoc} is zero
     */
    public double deletedRatio() {
        if (maxDoc == 0) {
            return 0.0D;
        }
        return (double) deletedCount / (double) maxDoc;
    }
}

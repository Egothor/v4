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

package org.egothor.kernel.resident;

import org.egothor.kernel.api.live.LiveDocsView;
import org.egothor.kernel.resident.internal.persistence.ResidentLiveDocsBatchFilter;
import org.egothor.kernel.resident.internal.persistence.ResidentLiveDocsHitSink;

/**
 * Live-docs projection that marks the full local document range as live.
 *
 * <p>This implementation is intentionally strict about bounds and rejects out-of-range document ids
 * rather than silently returning false. It is immutable and therefore thread-safe for concurrent read
 * access.</p>
 */
final class ResidentAllLiveDocs implements LiveDocsView, ResidentLiveDocsBatchFilter {

    private final int maxDoc;

    /**
     * Creates a strict live-doc view that treats every id in {@code [0, maxDoc)} as live.
     *
     * @param maxDoc maximum document identifier plus one
     */
    ResidentAllLiveDocs(final int maxDoc) {
        if (maxDoc < 0) {
            throw new IllegalArgumentException("maxDoc must be non-negative: " + maxDoc);
        }
        this.maxDoc = maxDoc;
    }

    @Override
    public boolean isLive(final int localDocId) {
        if (localDocId < 0 || localDocId >= this.maxDoc) {
            throw new IllegalArgumentException("localDocId is outside the live-doc range: " + localDocId);
        }
        return true;
    }

    @Override
    public int maxDoc() {
        return this.maxDoc;
    }

    @Override
    public int liveCount() {
        return this.maxDoc;
    }

    @Override
    public long offerLiveBatch(
            final long barrelId,
            final int[] localDocIds,
            final int[] frequencies,
            final int batchCount,
            final ResidentLiveDocsHitSink sink) {
        for (int index = 0; index < batchCount; index++) {
            sink.acceptLiveHit(barrelId, localDocIds[index], frequencies[index]);
        }
        return batchCount;
    }
}

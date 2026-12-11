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

import java.util.List;
import org.egothor.kernel.query.execution.ExactBooleanExecutionHit;

/**
 * Detached, bounded physical evidence for the first ranked query-string window.
 *
 * <p>The window contains no document keys, metadata, open cursors, reader leases or mutable
 * snapshots. Each primitive array is owned by this object and is accessible only through checked
 * scalar getters. Its manifest generation identifies the exact snapshot used for execution; it
 * does not keep that generation pinned after return. Callers must revalidate all contributing
 * sources and materialize displayed rows under a new snapshot of that exact generation.</p>
 *
 * <p>Instances are immutable, thread-safe and resource-free. Memory use is proportional to the
 * number of returned candidates, with 32 bytes of primitive evidence per row before array headers
 * and alignment. The caller must enforce its own aggregate result and cache byte limits.</p>
 */
public final class ResidentCandidateWindow {

    private final long manifestGeneration;
    private final ResidentCandidateSource source;
    private final long[] barrelIds;
    private final int[] barrelOrders;
    private final long[] barrelGenerations;
    private final int[] localDocIds;
    private final double[] scores;

    ResidentCandidateWindow(
            final ResidentCandidateSource source,
            final long manifestGeneration,
            final List<ExactBooleanExecutionHit> hits) {
        this.source = java.util.Objects.requireNonNull(source, "source");
        if (manifestGeneration < 0L) {
            throw new IllegalArgumentException("Manifest generation must be non-negative.");
        }
        this.manifestGeneration = manifestGeneration;
        final int count = hits.size();
        this.barrelIds = new long[count];
        this.barrelOrders = new int[count];
        this.barrelGenerations = new long[count];
        this.localDocIds = new int[count];
        this.scores = new double[count];
        for (int index = 0; index < count; index++) {
            final ExactBooleanExecutionHit hit = hits.get(index);
            barrelIds[index] = hit.barrelId();
            barrelOrders[index] = hit.barrelOrder();
            barrelGenerations[index] = hit.barrelGeneration();
            localDocIds[index] = hit.localDocId();
            scores[index] = hit.score();
        }
    }

    /**
     * Returns the opaque source-instance token required for later materialization.
     *
     * @return token of the kernel instance that executed this window
     */
    public ResidentCandidateSource source() {
        return source;
    }

    /**
     * Returns the generation pinned during execution.
     *
     * @return exact manifest generation
     */
    public long manifestGeneration() {
        return manifestGeneration;
    }

    /**
     * Returns the number of sorted first-window candidates.
     *
     * @return candidate count
     */
    public int size() {
        return scores.length;
    }

    /**
     * Returns the source barrel identifier at a zero-based local rank.
     *
     * @param rank zero-based local rank
     * @return source barrel identifier
     * @throws IndexOutOfBoundsException if {@code rank} is outside this window
     */
    public long barrelId(final int rank) {
        return barrelIds[rank];
    }

    /**
     * Returns the source barrel's position in the pinned manifest at a zero-based local rank.
     *
     * @param rank zero-based local rank
     * @return source barrel order
     * @throws IndexOutOfBoundsException if {@code rank} is outside this window
     */
    public int barrelOrder(final int rank) {
        return barrelOrders[rank];
    }

    /**
     * Returns the immutable source barrel generation at a zero-based local rank.
     *
     * @param rank zero-based local rank
     * @return source barrel generation
     * @throws IndexOutOfBoundsException if {@code rank} is outside this window
     */
    public long barrelGeneration(final int rank) {
        return barrelGenerations[rank];
    }

    /**
     * Returns the barrel-local document identifier at a zero-based local rank.
     *
     * @param rank zero-based local rank
     * @return barrel-local document identifier
     * @throws IndexOutOfBoundsException if {@code rank} is outside this window
     */
    public int localDocId(final int rank) {
        return localDocIds[rank];
    }

    /**
     * Returns the local score at a zero-based rank, before any metaindex weight is applied.
     *
     * @param rank zero-based local rank
     * @return local score, which the product layer must validate for finiteness before disclosure
     * @throws IndexOutOfBoundsException if {@code rank} is outside this window
     */
    public double score(final int rank) {
        return scores[rank];
    }
}

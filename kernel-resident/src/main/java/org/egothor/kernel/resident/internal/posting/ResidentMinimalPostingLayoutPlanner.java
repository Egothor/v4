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

/**
 * Minimal deterministic layout planner for compact packed resident posting payloads.
 *
 * <p>Each slice stores its smallest document lane as a contiguous interval, bitmap, or Pack7
 * delta stream. The frequency lane uses positive Pack7 integers for every representation.</p>
 */
final class ResidentMinimalPostingLayoutPlanner {

    static final String CODEC_DESCRIPTION =
            "Per-slice contiguous range, bitmap or Pack7 document deltas with Pack7 frequencies";

    /**
     * Default compact page target in bytes used by benchmark and production defaults.
     */
    static final int DEFAULT_PAGE_TARGET_BYTES = 4096;
    /**
     * Canonical key ordering for sorted FieldTermKey encoding in the compact planner.
     */
    static final String SIGNED_TERM_ORDERING = "fieldId, signed termHashHigh, signed termHashLow";

    /**
     * Utility class; prevents instantiation.
     */
    private ResidentMinimalPostingLayoutPlanner() {
    }

    /**
     * Validates logical page target bounds for posting pack planning.
     *
     * @param pageTargetBytes configured target bytes
     * @return validated target bytes
     * @throws IllegalArgumentException if target is below minimum
     */
    static int validatePageTargetBytes(final int pageTargetBytes) {
        if (pageTargetBytes < 16) {
            throw new IllegalArgumentException("pageTargetBytes must be at least 16: " + pageTargetBytes);
        }
        return pageTargetBytes;
    }

    /**
     * Produces a deterministic compact layout plan for a posting index reconstruction.
     *
     * <p>The planner currently uses the minimal implementation and emits compact layout metadata that
     * downstream builders and diagnostics can validate.</p>
     *
     * @param pageTargetBytes logical page target in bytes
     * @param termCount distinct term count
     * @param sliceCount planned posting slice count
     * @param physicalPageCount planned physical payload page count
     * @param payloadBytes total payload bytes
     * @return stable layout plan
     */
    static ResidentPostingLayoutPlan plan(
            final int pageTargetBytes,
            final int termCount,
            final int sliceCount,
            final int physicalPageCount,
            final int payloadBytes) {
        final int validatedPageTargetBytes = validatePageTargetBytes(pageTargetBytes);
        return new ResidentPostingLayoutPlan(
                validatedPageTargetBytes,
                new ResidentLayoutExplanation(
                        "resident-pack7-v0",
                        validatedPageTargetBytes,
                        termCount,
                        sliceCount,
                        physicalPageCount,
                        payloadBytes,
                        SIGNED_TERM_ORDERING,
                        CODEC_DESCRIPTION));
    }
}

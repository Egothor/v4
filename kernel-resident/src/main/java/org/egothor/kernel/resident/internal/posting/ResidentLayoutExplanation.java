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
 * Immutable explanation of a layout decision made during posting encoding.
 *
 * <p>The record captures deterministic planner inputs and derived metrics needed for diagnostics and
 * compatibility checks between rebuild and snapshot consumption.</p>
 */
record ResidentLayoutExplanation(
        String layoutMode,
        int pageTargetBytes,
        int termCount,
        int sliceCount,
        int physicalPageCount,
        int payloadBytes,
        String termOrdering,
        String codecDescription) {

    /**
     * Validates a retained diagnostic explanation emitted by the planner.
     *
     * @param layoutMode stable layout identifier
     * @param pageTargetBytes logical page target in bytes used for framing
     * @param termCount number of terms in the indexed barrel
     * @param sliceCount number of posting slices produced
     * @param physicalPageCount number of physical payload pages
     * @param payloadBytes total payload byte length
     * @param termOrdering deterministic term ordering contract
     * @param codecDescription codec family and encoded stream type
     */
    ResidentLayoutExplanation {
        if (layoutMode == null || layoutMode.isBlank()) {
            throw new IllegalArgumentException("layoutMode must not be blank.");
        }
        if (pageTargetBytes <= 0) {
            throw new IllegalArgumentException("pageTargetBytes must be positive: " + pageTargetBytes);
        }
        if (termCount < 0) {
            throw new IllegalArgumentException("termCount must be non-negative: " + termCount);
        }
        if (sliceCount < 0) {
            throw new IllegalArgumentException("sliceCount must be non-negative: " + sliceCount);
        }
        if (physicalPageCount < 0) {
            throw new IllegalArgumentException("physicalPageCount must be non-negative: " + physicalPageCount);
        }
        if (payloadBytes < 0) {
            throw new IllegalArgumentException("payloadBytes must be non-negative: " + payloadBytes);
        }
        if (termOrdering == null || termOrdering.isBlank()) {
            throw new IllegalArgumentException("termOrdering must not be blank.");
        }
        if (codecDescription == null || codecDescription.isBlank()) {
            throw new IllegalArgumentException("codecDescription must not be blank.");
        }
    }
}

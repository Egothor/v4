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

package org.egothor.kernel.api.posting;

import java.util.List;
import java.util.Objects;

/**
 * Deterministic output of posting layout planning for one posting list.
 *
 * <p>The plan is immutable and thread-safe. Frame decisions are defensively copied and remain
 * ordered by physical layout. Page sizing is byte-oriented; a page target is a storage/layout hint,
 * not a fixed posting-count invariant.
 *
 * @param pageTargetBytes target payload bytes per posting page
 * @param framePlans ordered immutable frame-level codec decisions
 * @param estimatedPayloadBytes estimated total payload bytes for the posting list
 * @param explanation stable human-readable reason for the selected layout, suitable for diagnostics
 */
public record PostingLayoutPlan(int pageTargetBytes, List<PostingFramePlan> framePlans, int estimatedPayloadBytes,
                                String explanation) {

    /**
     * Creates a validated immutable layout plan.
     */
    public PostingLayoutPlan {
        if (pageTargetBytes <= 0) {
            throw new IllegalArgumentException("pageTargetBytes must be positive: " + pageTargetBytes);
        }
        Objects.requireNonNull(framePlans, "framePlans");
        if (framePlans.isEmpty()) {
            throw new IllegalArgumentException("framePlans must not be empty.");
        }
        for (int index = 0; index < framePlans.size(); index++) {
            Objects.requireNonNull(framePlans.get(index), "framePlans[" + index + "]");
        }
        if (estimatedPayloadBytes < 0) {
            throw new IllegalArgumentException("estimatedPayloadBytes must be non-negative: " + estimatedPayloadBytes);
        }
        explanation = Objects.requireNonNull(explanation, "explanation");
        if (explanation.isBlank()) {
            throw new IllegalArgumentException("explanation must not be blank.");
        }
        framePlans = List.copyOf(framePlans);
    }
}

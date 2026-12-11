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

package org.egothor.kernel.api.diagnostics;

import java.util.List;
import java.util.Objects;

/**
 * Explain output for one posting layout decision.
 *
 * @param layoutMode symbolic selected layout mode
 * @param pageTargetBytes selected target page bytes
 * @param estimatedPayloadBytes estimated encoded payload bytes
 * @param reasons immutable diagnostic reasons
 */
public record PostingLayoutExplanation(String layoutMode, int pageTargetBytes, int estimatedPayloadBytes,
                                       List<DiagnosticMessage> reasons) {

    /**
     * Creates a validated posting layout explanation.
     */
    public PostingLayoutExplanation {
        layoutMode = requireNonBlank(layoutMode, "layoutMode");
        if (pageTargetBytes <= 0) {
            throw new IllegalArgumentException("pageTargetBytes must be positive: " + pageTargetBytes);
        }
        if (estimatedPayloadBytes < 0) {
            throw new IllegalArgumentException("estimatedPayloadBytes must be non-negative: " + estimatedPayloadBytes);
        }
        Objects.requireNonNull(reasons, "reasons");
        for (int index = 0; index < reasons.size(); index++) {
            Objects.requireNonNull(reasons.get(index), "reasons[" + index + "]");
        }
        reasons = List.copyOf(reasons);
    }

    private static String requireNonBlank(final String value, final String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
        return value;
    }
}

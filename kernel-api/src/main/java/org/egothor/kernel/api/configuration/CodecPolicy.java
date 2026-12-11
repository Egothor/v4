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

package org.egothor.kernel.api.configuration;

import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.posting.PostingCodecKind;

/**
 * Codec selection policy used by posting layout planners.
 *
 * @param allowedCodecs ordered immutable set of codec families that planners may select
 * @param maxCodecKindsPerList maximum distinct codec families allowed inside one posting list
 * @param minGainForCodecSwitch minimum estimated relative gain required to switch codec kinds
 */
public record CodecPolicy(List<PostingCodecKind> allowedCodecs, int maxCodecKindsPerList,
                          double minGainForCodecSwitch) {

    /**
     * Creates a validated codec policy.
     */
    public CodecPolicy {
        Objects.requireNonNull(allowedCodecs, "allowedCodecs");
        if (allowedCodecs.isEmpty()) {
            throw new IllegalArgumentException("allowedCodecs must not be empty.");
        }
        for (int index = 0; index < allowedCodecs.size(); index++) {
            Objects.requireNonNull(allowedCodecs.get(index), "allowedCodecs[" + index + "]");
        }
        if (maxCodecKindsPerList <= 0) {
            throw new IllegalArgumentException("maxCodecKindsPerList must be positive: " + maxCodecKindsPerList);
        }
        if (!Double.isFinite(minGainForCodecSwitch) || minGainForCodecSwitch < 0.0D) {
            throw new IllegalArgumentException("minGainForCodecSwitch must be finite and non-negative: "
                    + minGainForCodecSwitch);
        }
        allowedCodecs = List.copyOf(allowedCodecs);
    }
}

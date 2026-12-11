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

package org.egothor.kernel.api.analysis.compatibility;

import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;

/**
 * Recommended query-side analyzer pipeline for a target index analyzer and capability.
 *
 * <p>Recommendations are generated from the authoritative known analyzer compatibility catalog.
 * Every returned recommendation must be accepted by the catalog checker for the same target
 * analyzer and capability. Instances are immutable, thread-safe, and resource-free.</p>
 *
 * @param queryAnalyzer recommended query analyzer descriptor
 * @param capability query capability for the recommendation
 * @param reason catalog reason for the recommendation
 * @param notes immutable explanatory notes
 */
public record AnalyzerQueryPipelineRecommendation(
        AnalyzerProfileDescriptor queryAnalyzer,
        AnalyzerQueryCapability capability,
        AnalyzerCompatibilityReason reason,
        List<String> notes) {

    /**
     * Creates a validated recommendation.
     *
     * @throws NullPointerException if any required value is {@code null}
     */
    public AnalyzerQueryPipelineRecommendation {
        queryAnalyzer = Objects.requireNonNull(queryAnalyzer, "queryAnalyzer");
        capability = Objects.requireNonNull(capability, "capability");
        reason = Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(notes, "notes");
        for (int index = 0; index < notes.size(); index++) {
            AnalyzerCompatibilityDiagnostic.requireNonBlank(notes.get(index), "notes[" + index + "]");
        }
        notes = List.copyOf(notes);
    }
}

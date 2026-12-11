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

import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;

/**
 * One approved analyzer compatibility mapping exposed by the known catalog.
 *
 * <p>A mapping is immutable, thread-safe, and resource-free. It records catalog evidence only; it
 * does not execute analyzers, carry query text, or authorize a request by itself. Callers should
 * still use an {@link AnalyzerCompatibilityChecker} for a decision when binding a concrete query
 * pipeline to a target indexed field term-space.</p>
 *
 * @param targetIndexAnalyzer target indexed analyzer descriptor
 * @param queryAnalyzer query analyzer descriptor
 * @param capability query capability
 * @param reason approval reason
 */
public record AnalyzerCompatibilityMapping(
        AnalyzerProfileDescriptor targetIndexAnalyzer,
        AnalyzerProfileDescriptor queryAnalyzer,
        AnalyzerQueryCapability capability,
        AnalyzerCompatibilityReason reason) {

    /**
     * Creates a validated mapping.
     *
     * <p>The constructor defensively validates references only. The catalog is responsible for
     * exposing only mappings that it approves for the supplied descriptors and capability.</p>
     *
     * @throws NullPointerException if any parameter is {@code null}
     */
    public AnalyzerCompatibilityMapping {
        targetIndexAnalyzer = Objects.requireNonNull(targetIndexAnalyzer, "targetIndexAnalyzer");
        queryAnalyzer = Objects.requireNonNull(queryAnalyzer, "queryAnalyzer");
        capability = Objects.requireNonNull(capability, "capability");
        reason = Objects.requireNonNull(reason, "reason");
    }
}

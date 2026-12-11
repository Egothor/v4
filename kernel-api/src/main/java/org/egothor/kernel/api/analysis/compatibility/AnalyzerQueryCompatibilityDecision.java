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
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;

/**
 * Compatibility decision for one query analyzer descriptor against one target index analyzer
 * descriptor and query capability.
 *
 * <p>Accepted decisions always expose the target indexed analyzer id as the term-hash analyzer
 * identity. Query analyzer descriptor identity remains diagnostic and validation evidence only.
 * Instances are immutable, thread-safe, and resource-free.</p>
 *
 * @param status accepted or rejected status
 * @param reason primary machine-readable reason
 * @param capability requested query capability
 * @param targetAnalyzerId target indexed analyzer id used for term-hash preimages when accepted
 * @param queryAnalyzerId query analyzer descriptor id
 * @param diagnostics immutable diagnostics
 */
public record AnalyzerQueryCompatibilityDecision(
        AnalyzerCompatibilityStatus status,
        AnalyzerCompatibilityReason reason,
        AnalyzerQueryCapability capability,
        AnalyzerId targetAnalyzerId,
        AnalyzerId queryAnalyzerId,
        List<AnalyzerCompatibilityDiagnostic> diagnostics) {

    /**
     * Creates a validated decision.
     *
     * @throws NullPointerException if any required value is {@code null}
     */
    public AnalyzerQueryCompatibilityDecision {
        status = Objects.requireNonNull(status, "status");
        reason = Objects.requireNonNull(reason, "reason");
        capability = Objects.requireNonNull(capability, "capability");
        targetAnalyzerId = Objects.requireNonNull(targetAnalyzerId, "targetAnalyzerId");
        queryAnalyzerId = Objects.requireNonNull(queryAnalyzerId, "queryAnalyzerId");
        Objects.requireNonNull(diagnostics, "diagnostics");
        for (int index = 0; index < diagnostics.size(); index++) {
            Objects.requireNonNull(diagnostics.get(index), "diagnostics[" + index + "]");
        }
        diagnostics = List.copyOf(diagnostics);
    }

    /**
     * Creates an accepted decision.
     *
     * @param reason acceptance reason
     * @param capability query capability
     * @param target target index analyzer descriptor
     * @param query query analyzer descriptor
     * @return accepted decision
     * @throws NullPointerException if any parameter is {@code null}
     */
    public static AnalyzerQueryCompatibilityDecision accepted(
            final AnalyzerCompatibilityReason reason,
            final AnalyzerQueryCapability capability,
            final AnalyzerProfileDescriptor target,
            final AnalyzerProfileDescriptor query) {
        return new AnalyzerQueryCompatibilityDecision(
                AnalyzerCompatibilityStatus.ACCEPTED,
                reason,
                capability,
                Objects.requireNonNull(target, "target").analyzerId(),
                Objects.requireNonNull(query, "query").analyzerId(),
                List.of(new AnalyzerCompatibilityDiagnostic(
                        reason,
                        "catalog",
                        "Query analyzer is authorized for the target indexed analyzer term-space.")));
    }

    /**
     * Creates a rejected decision.
     *
     * @param reason rejection reason
     * @param capability query capability
     * @param target target index analyzer descriptor
     * @param query query analyzer descriptor
     * @param component descriptor component or catalog requirement
     * @param message bounded explanation
     * @return rejected decision
     * @throws NullPointerException if any parameter is {@code null}
     */
    public static AnalyzerQueryCompatibilityDecision rejected(
            final AnalyzerCompatibilityReason reason,
            final AnalyzerQueryCapability capability,
            final AnalyzerProfileDescriptor target,
            final AnalyzerProfileDescriptor query,
            final String component,
            final String message) {
        return new AnalyzerQueryCompatibilityDecision(
                AnalyzerCompatibilityStatus.REJECTED,
                reason,
                capability,
                Objects.requireNonNull(target, "target").analyzerId(),
                Objects.requireNonNull(query, "query").analyzerId(),
                List.of(new AnalyzerCompatibilityDiagnostic(reason, component, message)));
    }

    /**
     * Returns whether this decision accepted the requested mapping.
     *
     * @return {@code true} when accepted
     */
    public boolean accepted() {
        return status == AnalyzerCompatibilityStatus.ACCEPTED;
    }

    /**
     * Returns the analyzer id to use in term-hash preimages.
     *
     * @return target indexed analyzer id
     * @throws IllegalStateException if this decision rejected the mapping
     */
    public AnalyzerId termHashAnalyzerId() {
        if (!accepted()) {
            throw new IllegalStateException("Rejected analyzer compatibility decision has no term-hash identity.");
        }
        return targetAnalyzerId;
    }
}

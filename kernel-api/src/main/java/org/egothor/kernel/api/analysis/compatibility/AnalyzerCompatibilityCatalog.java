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
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;

/**
 * Authoritative catalog of approved GDBS-known analyzer compatibility mappings.
 *
 * <p>A catalog is a control-plane object. It inspects immutable analyzer descriptors and returns
 * immutable decisions or recommendations without executing analyzers, loading resources, opening
 * files, consulting schema state, or touching posting/scoring data. Implementations must be
 * thread-safe or document stricter ownership. Returned recommendations are required to be accepted
 * by {@link #check(AnalyzerProfileDescriptor, AnalyzerProfileDescriptor, AnalyzerQueryCapability)}
 * for the same target descriptor and capability.</p>
 *
 * <p>Catalogs must fail closed for mappings that are not exact descriptor identity and are not
 * explicitly approved by the catalog. Human-readable analyzer names are diagnostic only and must
 * not be used as compatibility evidence.</p>
 */
public interface AnalyzerCompatibilityCatalog {

    /**
     * Checks one query-to-index analyzer mapping.
     *
     * @param targetIndexAnalyzer target indexed analyzer descriptor
     * @param queryAnalyzer query analyzer descriptor
     * @param capability requested query capability
     * @return immutable compatibility decision; accepted decisions identify the target indexed
     *         analyzer id as the term-hash analyzer id
     * @throws NullPointerException if any parameter is {@code null}
     */
    AnalyzerQueryCompatibilityDecision check(
            AnalyzerProfileDescriptor targetIndexAnalyzer,
            AnalyzerProfileDescriptor queryAnalyzer,
            AnalyzerQueryCapability capability);

    /**
     * Returns query analyzer recommendations for a target index analyzer and capability.
     *
     * @param targetIndexAnalyzer target indexed analyzer descriptor
     * @param capability requested query capability
     * @return immutable recommendations, each accepted by {@link #check(AnalyzerProfileDescriptor,
     *         AnalyzerProfileDescriptor, AnalyzerQueryCapability)} for the same target descriptor
     *         and capability
     * @throws NullPointerException if a parameter is {@code null}
     */
    List<AnalyzerQueryPipelineRecommendation> recommendations(
            AnalyzerProfileDescriptor targetIndexAnalyzer,
            AnalyzerQueryCapability capability);
}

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

package org.egothor.kernel.api.analysis;

import java.util.Objects;

/**
 * Query-time analyzer compatibility policy.
 *
 * <p>Equal analyzer names are not sufficient for query execution against indexed term evidence.
 * The default Gamma G1 policy requires exact equality of compatibility fingerprints derived from
 * canonical descriptor bytes and represented by the full {@link AnalyzerId}. Instances are enum
 * constants and are immutable, thread-safe, and resource-free. Policy checks compare precomputed
 * compatibility identities after descriptor construction and perform no I/O, registry lookup, or
 * analyzer execution.</p>
 *
 * <p>This policy is a fail-closed descriptor-equivalence check for the initial built-in surface. It
 * does not define a complete future query-binding model. Future query analyzers may have their own
 * descriptors for validation and diagnostics while being explicitly bound to an indexed analyzer
 * term space. In that model, query-produced canonical bytes must be hashed with the target index
 * {@link AnalyzerId}, not with an unrelated query analyzer descriptor id.</p>
 */
public enum AnalyzerCompatibilityPolicy {

    /**
     * Accepts only descriptors with equal canonical compatibility fingerprints.
     */
    EXACT_DESCRIPTOR_IDENTITY;

    /**
     * Returns whether a query analyzer descriptor is exactly compatible with index evidence
     * produced by another analyzer descriptor under this initial policy.
     *
     * @param indexedAnalyzer analyzer descriptor used for indexed evidence
     * @param queryAnalyzer analyzer descriptor proposed for query normalization
     * @return {@code true} when the descriptors are compatible under this policy; otherwise
     *         {@code false}
     * @throws NullPointerException if either descriptor is {@code null}
     */
    public boolean accepts(
            final AnalyzerProfileDescriptor indexedAnalyzer,
            final AnalyzerProfileDescriptor queryAnalyzer) {
        Objects.requireNonNull(indexedAnalyzer, "indexedAnalyzer");
        Objects.requireNonNull(queryAnalyzer, "queryAnalyzer");
        return indexedAnalyzer.isEquivalentTo(queryAnalyzer);
    }

    /**
     * Requires query-time analyzer compatibility and throws a controlled validation exception if
     * the descriptors are not compatible.
     *
     * <p>The exception message is intentionally descriptor-neutral and does not include analyzer
     * names, option values, resource fingerprints, or other configuration content.</p>
     *
     * @param indexedAnalyzer analyzer descriptor used for indexed evidence
     * @param queryAnalyzer analyzer descriptor proposed for query normalization
     * @throws NullPointerException if either descriptor is {@code null}
     * @throws IllegalArgumentException if the descriptors are not compatible under this policy
     */
    public void requireCompatible(
            final AnalyzerProfileDescriptor indexedAnalyzer,
            final AnalyzerProfileDescriptor queryAnalyzer) {
        if (!accepts(indexedAnalyzer, queryAnalyzer)) {
            throw new IllegalArgumentException(
                    "Query analyzer is not compatible with the indexed analyzer descriptor.");
        }
    }
}

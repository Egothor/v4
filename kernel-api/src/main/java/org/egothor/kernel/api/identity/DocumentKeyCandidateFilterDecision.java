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

package org.egothor.kernel.api.identity;

/**
 * Reports the effective candidate-filter action selected for a resolver decision.
 *
 * <p>The decision is diagnostic control-plane data for one resolver operation or pre-lookup
 * diagnostics value. It is not a correctness input, is not persisted as authoritative metadata, and
 * does not expose physical document locations. Resolver correctness must come from authoritative
 * barrel-owned identity metadata and the selected
 * {@link DocumentMutationResolverStrategy}, not from this enum.</p>
 *
 * <p>A decision describes build or selection behavior, not the mathematical result of a filter
 * probe. Probe counters such as
 * {@link DocumentMutationResolverDiagnostics#filterAbsentSkipCount()} and
 * {@link DocumentMutationResolverDiagnostics#filterMaybeCount()} describe how many barrels were
 * skipped or continued after trusted filter probes.</p>
 *
 * <p>Enum constants are immutable and thread-safe.</p>
 */
public enum DocumentKeyCandidateFilterDecision {

    /**
     * No filter was built for the resolver decision.
     *
     * <p>Callers must inspect the configured
     * {@link DocumentMutationResolverDiagnostics#candidateFilterPolicy()} to distinguish
     * {@link DocumentKeyCandidateFilterPolicy#STATIC_NONE} hard-off configuration from an
     * adaptive operation that left filtering effectively off because current local statistics did
     * not justify a build.</p>
     */
    NONE,

    /**
     * A filter was already expected from publication-time eager building.
     *
     * <p>This decision records that the effective path was the eager policy path. It does not
     * guarantee that every active keyed barrel had a usable filter; missing, corrupt, or
     * unsupported filters must still degrade safely and are reflected by the filter availability
     * counters.</p>
     */
    EAGER_ON_BARREL_PUBLICATION,

    /**
     * A filter was built or selected lazily during resolver access.
     *
     * <p>Lazy selection may include adaptive construction when the active policy is
     * {@link DocumentKeyCandidateFilterPolicy#ADAPTIVE}. The constructed filter is a derived
     * accelerator and must be validated before it can skip a barrel.</p>
     */
    LAZY_ON_FIRST_USE
}

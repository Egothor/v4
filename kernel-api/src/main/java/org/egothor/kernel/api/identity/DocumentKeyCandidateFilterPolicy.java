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
 * Defines when optional per-barrel document-key candidate filters may be built and used.
 *
 * <p>The policy controls only derived filter accelerators used by
 * {@link DocumentMutationResolverStrategy#BARREL_KEY_FILTERED_LOOKUP}. It does not change
 * authoritative document identity, does not make filters correctness-critical, does not publish a
 * manifest generation by itself, and does not authorize a central document routing table. Missing,
 * corrupt, unsupported, stale, or untrusted filters must degrade to barrel-local lookup or to the
 * explicitly configured resolver fallback path.</p>
 *
 * <p>A filter policy is a control-plane performance choice. Eager policies move filter build cost
 * toward barrel publication or open-time preparation. Lazy and adaptive policies may move that cost
 * onto the first useful resolver access. In all cases, a filter may skip a barrel only when it has
 * been validated as no-false-negative for the authoritative identity metadata of that barrel.
 * False positives are permitted and are reported through resolver diagnostics when observed.</p>
 *
 * <p>Enum constants are immutable and thread-safe.</p>
 */
public enum DocumentKeyCandidateFilterPolicy {

    /**
     * Hard-off configuration.
     *
     * <p>No filter is built, loaded, or consulted. This differs from an adaptive effective
     * {@link DocumentKeyCandidateFilterDecision#NONE} decision, which may change later when local
     * statistics justify building a filter. {@code STATIC_NONE} is therefore a stable
     * configuration contract, not merely a runtime observation.</p>
     */
    STATIC_NONE,

    /**
     * Build or prepare candidate filters for newly published barrels when filtered lookup is
     * enabled.
     *
     * <p>This policy favors lower resolver latency for later negative lookups at the cost of
     * additional publication, reopen, memory, and optional sidecar I/O work. Failure to build or
     * load a filter must disable only the accelerator for the affected barrel.</p>
     */
    STATIC_EAGER,

    /**
     * Build a candidate filter on first useful resolver access when the filter is missing.
     *
     * <p>This policy avoids eager work for barrels that may never receive document-key resolver
     * probes. The first access that materializes a filter may pay allocation, CPU, and optional
     * sidecar write cost. Concurrent implementations must ensure that racing lazy builds either
     * publish one trusted immutable filter or safely discard redundant derived results.</p>
     */
    STATIC_LAZY,

    /**
     * Let the resident built-in adaptive policy choose whether a barrel should remain unfiltered
     * or should build a lazy filter.
     *
     * <p>The default resident adaptive policy is deterministic, bounded to the owning kernel
     * instance, and performance-only. A wrong adaptive decision can make lookup slower but must not
     * change logical results. An adaptive effective
     * {@link DocumentKeyCandidateFilterDecision#NONE} means no filter was selected for that
     * resolver operation; it does not disable future adaptive filter construction.</p>
     */
    ADAPTIVE
}

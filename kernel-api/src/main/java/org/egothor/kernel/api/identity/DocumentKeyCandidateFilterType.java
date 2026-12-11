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
 * Names an optional per-barrel document-key candidate filter.
 *
 * <p>A candidate filter is a derived performance accelerator used before barrel-local
 * document-key lookup. It may answer only {@code definitely absent} or {@code maybe present} for a
 * key in one immutable barrel. It is not authoritative identity metadata, is not a lookup result,
 * does not produce physical document candidates, and must not be used as a tanker-level
 * {@code globalId -> barrel/localDocId} routing map. A {@code maybe present} answer must still be
 * resolved by the configured {@link DocumentMutationResolverStrategy} and validated against
 * authoritative barrel-owned identity metadata before a mutation is published.</p>
 *
 * <p>Filters may have false positives. A false positive can increase local lookup work but must
 * not change resolver results. False negatives are not accepted for a filter that is used to skip a
 * barrel. If a filter is missing, corrupt, unsupported, stale, or cannot be validated as
 * no-false-negative for the owning barrel identity metadata, the resolver must treat the filter as
 * unavailable and continue with local lookup or with the configured fallback path.</p>
 *
 * <p>This enum describes public control-plane configuration only. It does not define a persistent
 * format, resource ownership model, or in-memory representation. Individual implementations may
 * keep validated filters in heap memory, mapped memory, or another bounded representation, but
 * correctness must not depend on retaining any optional filter.</p>
 *
 * <p>Enum constants are immutable and thread-safe.</p>
 */
public enum DocumentKeyCandidateFilterType {

    /**
     * No candidate filter type is configured.
     *
     * <p>When paired with {@link DocumentKeyCandidateFilterPolicy#STATIC_NONE}, this is a hard-off
     * configuration: no candidate filter is built, loaded, or consulted. This type is distinct
     * from an effective {@link DocumentKeyCandidateFilterDecision#NONE} diagnostic decision under
     * {@link DocumentKeyCandidateFilterPolicy#ADAPTIVE}, where filtering may remain enabled but no
     * filter is currently considered economical for a particular resolver operation.</p>
     */
    NONE,

    /**
     * Cache-conscious blocked Bloom filter.
     *
     * <p>The filter is derived from barrel-owned document identity metadata and is valid only for
     * the immutable barrel generation that owns that metadata. False positives are expected and
     * cause the resolver to continue to barrel-local document-key lookup. A validated blocked Bloom
     * filter must not produce false negatives for keyed documents in its owning barrel; otherwise
     * it must be treated as unavailable and must not skip the barrel.</p>
     *
     * <p>The public contract intentionally does not expose hash functions, block geometry,
     * checksum layout, or sidecar file names. Those details belong to the implementation and
     * persistent-format layer. The API-level performance trade-off is a bounded extra memory and
     * build cost in exchange for avoiding many negative local key-index probes.</p>
     */
    BLOCKED_BLOOM
}

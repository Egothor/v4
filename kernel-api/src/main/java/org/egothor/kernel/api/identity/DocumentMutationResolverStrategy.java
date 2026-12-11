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
 * Names a document-key mutation resolution strategy.
 *
 * <p>Strategies are selected in the control plane by a
 * {@link DocumentMutationResolverProfile}. They must not be resolved through registry lookup or
 * reflection inside posting, scoring, or mutation publication hot loops. The enum names public
 * strategy contracts only; it does not expose persistent layout classes or implementation-private
 * lookup services.</p>
 *
 * <p>All strategies that produce physical candidates are snapshot-bound and barrel-local in their
 * physical interpretation. They must not expose stable public physical identity, and they must not
 * depend on a tanker-owned {@code globalId -> barrel/localDocId} routing map. Before publication,
 * returned candidates remain subject to live-document checks, uniqueness policy, collision policy,
 * and authoritative barrel-owned identity validation.</p>
 *
 * <p>Enum constants are immutable and thread-safe.</p>
 */
public enum DocumentMutationResolverStrategy {

    /**
     * No document-key resolver is configured.
     *
     * <p>A profile using this strategy must not produce physical candidates. Existing
     * delete/update-by-query behavior is unchanged.</p>
     */
    NONE,

    /**
     * Resolves keys through a barrel-local document-key lookup structure.
     *
     * <p>B1 defines the strategy name and validation contract only. The persistent barrel-local
     * document-key index is B2 scope. The strategy is barrel-local by contract and must not depend
     * on a tanker-level {@code globalId -> barrel/localDocId} map.</p>
     */
    BARREL_LOCAL_DOCUMENT_KEY_INDEX,

    /**
     * Resolves keys by first applying an optional barrel-local no-false-negative candidate filter
     * and then using the barrel-local document-key lookup structure for barrels that may contain
     * the key.
     *
     * <p>The filter is a derived performance accelerator only. It may skip barrels after a trusted
     * {@code definitely absent} result, but it must not return physical candidates, must not become
     * a correctness source, and must not replace publication-time validation against authoritative
     * barrel-owned identity metadata. False positives are allowed and continue to local lookup.
     * False negatives are not accepted for a filter used to skip a barrel. Missing, corrupt,
     * unsupported, stale, or untrusted filters must degrade to
     * {@link #BARREL_LOCAL_DOCUMENT_KEY_INDEX} behavior or to an explicitly configured fallback.</p>
     *
     * <p>The strategy trades memory, validation, and optional sidecar I/O for fewer negative local
     * lookup probes when many active keyed barrels are present. It is most useful for workloads
     * with high delete/update-by-key rates and a high fraction of absent keys.</p>
     */
    BARREL_KEY_FILTERED_LOOKUP,

    /**
     * Resolves keys by executing an exact keyword query over active barrels.
     *
     * <p>This strategy is an explicit compatibility fallback. It must not require a local lexicon,
     * must not become a hidden synthetic-token default, and can satisfy strict collision checking
     * only when an independent canonical key verification source is configured. It may scan every
     * active barrel, so candidate count and scanned-barrel diagnostics are part of its public
     * operational contract.</p>
     */
    EXACT_KEYWORD_QUERY
}

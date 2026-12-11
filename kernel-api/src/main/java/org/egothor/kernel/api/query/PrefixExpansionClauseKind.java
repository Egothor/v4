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

package org.egothor.kernel.api.query;

/**
 * Identifies the public query clause shape that produced a prefix expansion diagnostic.
 *
 * <p>The clause kind is diagnostic metadata. It is safe to expose to callers because it describes
 * the public query shape, not stored fields, raw document text, or implementation-private state.
 * Enum constants are immutable, thread-safe, allocate no per-query state, and perform no I/O.</p>
 */
public enum PrefixExpansionClauseKind {

    /**
     * A direct {@link PrefixQuery}.
     */
    PREFIX_QUERY,

    /**
     * A supported trailing {@link WildcardQuery} translated to {@link PrefixQuery}.
     *
     * <p>The B8 public contract covers only the unambiguous trailing-prefix shape such as
     * {@code abc*}. General wildcard, leading wildcard, infix wildcard, regex, automaton, range,
     * and full query-language syntax are outside this clause kind.</p>
     */
    WILDCARD_TRAILING_PREFIX,

    /**
     * An unsupported wildcard shape rejected before expansion.
     *
     * <p>No posting execution should occur for this clause kind. Implementations should fail
     * closed with diagnostics rather than attempting partial wildcard semantics.</p>
     */
    WILDCARD_UNSUPPORTED
}

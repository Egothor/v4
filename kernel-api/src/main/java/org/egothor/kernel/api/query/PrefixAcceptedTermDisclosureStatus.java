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
 * Reports how accepted expanded terms were handled in public diagnostics.
 *
 * <p>The status describes diagnostic disclosure only. It does not change query execution, scoring,
 * live-document filtering, or the set of accepted terms used internally for posting lookup. Enum
 * constants are immutable, thread-safe, allocate no per-query state, and perform no I/O.</p>
 */
public enum PrefixAcceptedTermDisclosureStatus {

    /**
     * Accepted terms were not requested by the caller or diagnostics were not configured to expose
     * them.
     */
    NOT_REQUESTED,

    /**
     * Accepted normalized term bytes are present in diagnostics.
     *
     * <p>When this status is used, the diagnostics object must contain exactly one
     * {@link PrefixExpandedTerm} for each accepted globally unique expanded term.</p>
     */
    EXPOSED,

    /**
     * Accepted terms are hidden by the caller's disclosure policy.
     */
    HIDDEN_BY_POLICY,

    /**
     * Accepted terms are hidden because the selected mode is hash-only.
     */
    HIDDEN_BY_HASH_ONLY,

    /**
     * Accepted terms could not be represented safely or were otherwise unavailable.
     *
     * <p>Typical causes include unavailable canonical term bytes, a runtime policy that forbids
     * vocabulary disclosure, or a degraded path that cannot provide complete accepted-term
     * evidence.</p>
     */
    UNAVAILABLE
}

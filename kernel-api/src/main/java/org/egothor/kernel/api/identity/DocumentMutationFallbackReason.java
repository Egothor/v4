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
 * Explains why a resolver used, skipped, or rejected a fallback strategy.
 *
 * <p>Fallback reasons are diagnostics for the resolver control plane. They do not change the
 * configured resolver profile and do not permit a resolver to use exact-keyword fallback when the
 * profile did not explicitly enable it.</p>
 *
 * <p>Enum constants are immutable and thread-safe.</p>
 */
public enum DocumentMutationFallbackReason {

    /**
     * No fallback was needed.
     */
    NONE,

    /**
     * The preferred resolver strategy is not supported by the opened kernel.
     *
     * <p>This can occur when a strategy name is part of the public API before its resident
     * implementation is available in the opened kernel.</p>
     */
    PREFERRED_STRATEGY_UNSUPPORTED,

    /**
     * The preferred resolver strategy requires a document-key index that is not present.
     *
     * <p>The absence of such an index must not be repaired by consulting a global routing map.</p>
     */
    MISSING_DOCUMENT_KEY_INDEX,

    /**
     * Fallback was disabled by the resolver profile.
     */
    FALLBACK_DISABLED,

    /**
     * The fallback strategy cannot satisfy the configured collision verification policy.
     *
     * <p>For example, exact-keyword fallback cannot satisfy strict collision checking when only a
     * hash match is available.</p>
     */
    COLLISION_VERIFICATION_UNAVAILABLE,

    /**
     * A strategy produced more candidates than the resolver profile permits materializing.
     *
     * <p>This reason protects callers from unbounded memory use and publication-time validation
     * cost.</p>
     */
    TOO_MANY_CANDIDATES
}

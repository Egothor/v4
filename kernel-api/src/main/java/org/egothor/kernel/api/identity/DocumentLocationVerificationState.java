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
 * Describes how strongly a resolver verified that a physical candidate belongs to a document key.
 *
 * <p>Verification state is separate from live-document state. A candidate can be live but
 * insufficiently verified for the configured collision policy, or verified but stale or deleted.
 * Publication code must evaluate both dimensions before applying a mutation.</p>
 *
 * <p>Enum constants are immutable and thread-safe.</p>
 */
public enum DocumentLocationVerificationState {

    /**
     * The candidate has not been verified against the requested key.
     *
     * <p>This state is diagnostic only and must not satisfy strict key resolution.</p>
     */
    UNVERIFIED,

    /**
     * The candidate matched the configured 128-bit key hash only.
     *
     * <p>This state satisfies {@link DocumentKeyCollisionPolicy#FAST_HASH_ONLY}, but it does not
     * satisfy {@link DocumentKeyCollisionPolicy#STRICT_COLLISION_CHECK} without an independent
     * canonical key verification source.</p>
     */
    HASH_MATCH_ONLY,

    /**
     * The candidate matched both the configured hash and canonical key verification source.
     *
     * <p>This is the expected accepted state for strict collision checking.</p>
     */
    CANONICAL_KEY_VERIFIED,

    /**
     * The resolver detected a hash collision and rejected the candidate.
     *
     * <p>A rejected candidate must not be used as a physical mutation target.</p>
     */
    HASH_COLLISION_REJECTED
}

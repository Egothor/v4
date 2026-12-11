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
 * Defines how a document mutation resolver treats equality of document-key hashes.
 *
 * <p>The policy is part of the document identity contract and must be selected explicitly by a
 * resolver profile. It determines whether a resolver may treat a 128-bit hash match as sufficient
 * identity evidence or must compare canonical key material through an implementation-owned
 * verification source. Instances of this enum are immutable and thread-safe.</p>
 */
public enum DocumentKeyCollisionPolicy {

    /**
     * Requires canonical key verification before accepting a hash match as the same logical key.
     *
     * <p>A resolver using this policy must have access to enough canonical key bytes, or to an
     * equivalent deterministic verification source, to reject a 128-bit hash collision. A resolver
     * that can only compare the hash must report an unsupported or unverified resolution instead of
     * silently treating the candidate as a verified match.</p>
     */
    STRICT_COLLISION_CHECK,

    /**
     * Treats equality of the configured 128-bit document-key hash as identity.
     *
     * <p>This mode is probabilistic. It avoids canonical key verification cost and storage, but it
     * deliberately accepts the residual collision risk of the configured hash function. Deployments
     * using this policy should document that identity is hash-only.</p>
     */
    FAST_HASH_ONLY
}

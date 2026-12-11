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

import java.util.Objects;

/**
 * Defines the identity semantics for document keys governed by one key policy.
 *
 * <p>The policy binds a stable key policy identifier to uniqueness and collision behavior. It does
 * not describe a physical lookup structure, a persistent file format, or a routing table. Instances
 * are immutable and thread-safe.</p>
 *
 * <p>The uniqueness policy is evaluated over live candidates in a manifest snapshot. Deleted
 * candidates may be reported for diagnostics and stale-plan rejection, but they do not satisfy a
 * live-key lookup. The collision policy determines whether equality of the configured key hash is
 * sufficient or whether a resolver must verify canonical key bytes before accepting a candidate.
 * Both policies are control-plane semantics and do not authorize a global physical document routing
 * map.</p>
 *
 * @param keyPolicyId stable key policy identifier
 * @param uniquenessPolicy live-key uniqueness contract
 * @param collisionPolicy hash collision verification contract
 */
public record DocumentIdentityPolicy(
        String keyPolicyId,
        DocumentKeyUniquenessPolicy uniquenessPolicy,
        DocumentKeyCollisionPolicy collisionPolicy) {

    /**
     * Creates a validated document identity policy.
     *
     * <p>The constructor performs no I/O and does not check whether an index contains compatible
     * document-key evidence for {@code keyPolicyId}.</p>
     *
     * @throws NullPointerException if a required component is {@code null}
     * @throws IllegalArgumentException if {@code keyPolicyId} is blank or too large
     */
    public DocumentIdentityPolicy {
        keyPolicyId = DocumentKey.validateKeyPolicyId(keyPolicyId);
        uniquenessPolicy = Objects.requireNonNull(uniquenessPolicy, "uniquenessPolicy");
        collisionPolicy = Objects.requireNonNull(collisionPolicy, "collisionPolicy");
    }

    /**
     * Creates a validated document identity policy.
     *
     * <p>This factory is equivalent to invoking the canonical constructor.</p>
     *
     * @param keyPolicyId stable key policy identifier
     * @param uniquenessPolicy live-key uniqueness contract
     * @param collisionPolicy hash collision verification contract
     * @return immutable identity policy
     * @throws NullPointerException if a required component is {@code null}
     * @throws IllegalArgumentException if validation fails
     */
    public static DocumentIdentityPolicy of(
            final String keyPolicyId,
            final DocumentKeyUniquenessPolicy uniquenessPolicy,
            final DocumentKeyCollisionPolicy collisionPolicy) {
        return new DocumentIdentityPolicy(keyPolicyId, uniquenessPolicy, collisionPolicy);
    }

    /**
     * Returns whether multiple live candidates are acceptable for the supplied operation.
     *
     * <p>Duplicate handling is intentionally operation-specific. Delete can accept duplicates only
     * when the policy permits duplicates and the caller requested delete-all semantics. Update is
     * rejected on duplicate live candidates in B1 because update remains delete plus add and the
     * public API does not define a multi-replacement update contract.</p>
     *
     * @param operation mutation operation being planned
     * @param deleteAllDuplicates whether delete planning requested deletion of every duplicate
     * @return {@code true} if duplicate candidates may be accepted
     * @throws NullPointerException if {@code operation} is {@code null}
     */
    public boolean permitsDuplicateLiveCandidates(
            final DocumentMutationOperation operation,
            final boolean deleteAllDuplicates) {
        Objects.requireNonNull(operation, "operation");
        if (this.uniquenessPolicy == DocumentKeyUniquenessPolicy.UNIQUE_REQUIRED) {
            return false;
        }
        return operation == DocumentMutationOperation.DELETE && deleteAllDuplicates;
    }
}

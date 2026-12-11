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

package org.egothor.kernel.query.execution;

import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.query.PrefixExpansionClauseKind;
import org.egothor.kernel.api.query.PrefixExpansionOptions;

/**
 * Request for provisional G7 prefix expansion.
 *
 * <p>This request is a query-execution boundary type, not a public query language. It carries one
 * already resolved target field, the target field analyzer identity, one analyzer-normalized
 * prefix byte sequence, and the existing B8 prefix policy. Implementations expand the prefix
 * against barrel-local lexicon evidence and return accepted primitive exact term identities for a
 * later logical prefix clause. Implementations must not execute postings, score documents, or
 * materialize public hits while handling this request.</p>
 *
 * <p>Instances are immutable, thread-safe, resource-free, and safe to retain. The normalized prefix
 * array is defensively copied on input and output. The request owns no snapshot, cursor, lexicon
 * handle, or analyzer workspace.</p>
 *
 * @param fieldId non-negative target schema field id
 * @param analyzerId target field index analyzer identity used for the expanded term space
 * @param normalizedPrefix non-empty analyzer-normalized prefix bytes
 * @param options B8 prefix expansion policy
 * @param clauseKind diagnostic clause kind for the expansion
 */
public record PrefixExpansionRequest(
        int fieldId,
        AnalyzerId analyzerId,
        byte[] normalizedPrefix,
        PrefixExpansionOptions options,
        PrefixExpansionClauseKind clauseKind) {

    /**
     * Creates a validated immutable prefix expansion request.
     *
     * @throws NullPointerException if any reference component is {@code null}
     * @throws IllegalArgumentException if {@code fieldId} is negative or the prefix is empty
     */
    public PrefixExpansionRequest {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        analyzerId = Objects.requireNonNull(analyzerId, "analyzerId");
        Objects.requireNonNull(normalizedPrefix, "normalizedPrefix");
        if (normalizedPrefix.length == 0) {
            throw new IllegalArgumentException("normalizedPrefix must not be empty.");
        }
        normalizedPrefix = Arrays.copyOf(normalizedPrefix, normalizedPrefix.length);
        options = Objects.requireNonNull(options, "options");
        clauseKind = Objects.requireNonNull(clauseKind, "clauseKind");
    }

    /**
     * Returns a defensive copy of the analyzer-normalized prefix bytes.
     *
     * @return non-empty prefix bytes owned by the caller
     */
    @Override
    public byte[] normalizedPrefix() {
        return Arrays.copyOf(this.normalizedPrefix, this.normalizedPrefix.length);
    }
}

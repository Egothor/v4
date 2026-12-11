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

import java.util.Arrays;
import java.util.Objects;

/**
 * Prefix query that requires local barrel lexicon enumeration for the target field.
 *
 * <p>The normalized prefix is defensively copied on input and output. This preserves record
 * immutability even though Java arrays are mutable reference types. Exact term lookup should use
 * {@link ExactTermQuery}; this query shape is reserved for capabilities that require term
 * enumeration inside each barrel that supports an appropriate local lexicon.
 *
 * <p>A kernel that supports this query expands the prefix against barrel-local lexicons for fields
 * that explicitly declare prefix capability, then executes accepted expanded terms through exact
 * numeric field-term lookup. Implementations must fail closed when prefix capability or required
 * local lexicon evidence is unavailable; they must not silently return an incomplete prefix result
 * by default. Unless an implementation exposes a separate expansion-limit option, a direct
 * {@code PrefixQuery} requests complete expansion subject to the implementation's documented hard
 * expanded-term maximum. When an implementation exposes an explicit bounded expansion strategy,
 * such as first-N or global IDF-like top-N selection, the bound applies to globally unique expanded
 * terms and accepted terms still execute through exact field-term lookup with ordinary query-time
 * visibility filtering.</p>
 *
 * <p>Prefix scoring is controlled by {@link PrefixExpansionOptions#scoringMode()} on the enclosing
 * {@link SearchRequest}. A matching document must be represented by at most one public hit even
 * when it contains several accepted expanded terms. Implementations must make incomplete recall
 * visible through diagnostics when an explicit degraded execution policy omits active barrels.</p>
 *
 * @param fieldId numeric schema field identifier
 * @param normalizedPrefix analyzer-normalized binary prefix representation
 */
public record PrefixQuery(int fieldId, byte[] normalizedPrefix) implements Query {

    /**
     * Creates a validated immutable prefix query.
     *
     * <p>The supplied prefix bytes are defensively copied during construction. Later caller
     * mutation of the array therefore cannot change this query. Empty prefixes are rejected
     * because this type represents bounded prefix enumeration, not a match-all query.</p>
     *
     * @param fieldId numeric schema field identifier; must be non-negative
     * @param normalizedPrefix non-empty analyzer-normalized prefix bytes owned by the caller
     * @throws NullPointerException if {@code normalizedPrefix} is {@code null}
     * @throws IllegalArgumentException if {@code fieldId} is negative or
     *         {@code normalizedPrefix} is empty
     */
    public PrefixQuery {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        Objects.requireNonNull(normalizedPrefix, "normalizedPrefix");
        if (normalizedPrefix.length == 0) {
            throw new IllegalArgumentException("normalizedPrefix must not be empty.");
        }
        normalizedPrefix = Arrays.copyOf(normalizedPrefix, normalizedPrefix.length);
    }

    /**
     * Returns a defensive copy of the analyzer-normalized binary prefix.
     *
     * @return non-empty prefix bytes owned by the caller
     */
    @Override
    public byte[] normalizedPrefix() {
        return Arrays.copyOf(normalizedPrefix, normalizedPrefix.length);
    }
}

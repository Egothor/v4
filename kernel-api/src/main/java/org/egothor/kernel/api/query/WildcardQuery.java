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
 * Wildcard query expression over analyzer-normalized term bytes.
 *
 * <p>This API type represents an explicit wildcard request by the caller; it is not an exact
 * literal query. Implementations may support only a subset of wildcard syntax. The resident B8
 * execution slice supports only the unambiguous trailing-prefix form {@code abc*}, which is
 * translated to a {@link PrefixQuery} with the same field and the prefix {@code abc} before
 * execution. Leading wildcard, infix wildcard, multiple wildcard, bare wildcard, question-mark
 * wildcard, escaped or ambiguous wildcard syntax, character classes, regular-expression
 * operators, automaton syntax, range syntax, and general query-language parsing are unsupported
 * unless a later implementation documents a broader contract. For the supported trailing-prefix
 * form, expansion strategy, degraded execution, accepted-term disclosure, diagnostics, and scoring
 * behavior are the same as for the equivalent {@link PrefixQuery}.</p>
 *
 * <p>The normalized pattern is defensively copied on input and output. This preserves record
 * immutability even though Java arrays are mutable reference types. Instances are immutable and
 * thread-safe. The record performs only structural validation that is independent of any specific
 * execution engine; unsupported wildcard shapes are rejected by the execution implementation with
 * {@link org.egothor.kernel.api.exception.UnsupportedQueryException}.</p>
 *
 * @param fieldId non-negative numeric field id
 * @param normalizedPattern non-empty analyzer-normalized wildcard pattern bytes
 */
public record WildcardQuery(int fieldId, byte[] normalizedPattern) implements Query {

    /**
     * Creates a validated wildcard query.
     *
     * <p>The supplied pattern bytes are defensively copied during construction. Later caller
     * mutation of the array therefore cannot change this query.</p>
     *
     * @param fieldId numeric schema field identifier; must be non-negative
     * @param normalizedPattern non-empty analyzer-normalized pattern bytes owned by the caller
     * @throws NullPointerException if {@code normalizedPattern} is {@code null}
     * @throws IllegalArgumentException if {@code fieldId} is negative or
     *         {@code normalizedPattern} is empty
     */
    public WildcardQuery {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        Objects.requireNonNull(normalizedPattern, "normalizedPattern");
        if (normalizedPattern.length == 0) {
            throw new IllegalArgumentException("normalizedPattern must not be empty.");
        }
        normalizedPattern = Arrays.copyOf(normalizedPattern, normalizedPattern.length);
    }

    /**
     * Returns a defensive copy of the normalized pattern.
     *
     * @return normalized pattern bytes owned by the caller
     */
    @Override
    public byte[] normalizedPattern() {
        return Arrays.copyOf(normalizedPattern, normalizedPattern.length);
    }
}

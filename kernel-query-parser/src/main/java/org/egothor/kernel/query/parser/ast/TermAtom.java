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

package org.egothor.kernel.query.parser.ast;

import java.util.Objects;

/**
 * Exact term syntax atom.
 *
 * <p>The term is the original query term text. It is not analyzer-normalized, hashed, bound to a
 * field, or checked against index capabilities. Instances are immutable, thread-safe, and
 * resource-free.</p>
 *
 * @param term original Unicode alphanumeric query term text
 * @param sourceSpan source span of the term
 */
public record TermAtom(String term, SourceSpan sourceSpan) implements QueryExpression {

    /**
     * Creates a validated exact term syntax atom.
     *
     * @throws NullPointerException if {@code term} or {@code sourceSpan} is {@code null}
     * @throws IllegalArgumentException if {@code term} is empty or contains a non-alphanumeric
     *         Unicode code point
     */
    public TermAtom {
        term = Objects.requireNonNull(term, "term");
        sourceSpan = Objects.requireNonNull(sourceSpan, "sourceSpan");
        if (!AstValidation.isUnicodeAlphanumericRun(term)) {
            throw new IllegalArgumentException("term must contain only Unicode letters or digits.");
        }
    }
}

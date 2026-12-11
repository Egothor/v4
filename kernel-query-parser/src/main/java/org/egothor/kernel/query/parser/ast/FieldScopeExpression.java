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
 * Field scope syntax applied to one atom or one parenthesized group.
 *
 * <p>The field name is the original ASCII-safe identifier text. This node does not resolve the
 * field to a schema field id and does not distribute grouped field scope into executable clauses.
 * Later binding/planning layers decide how to transform the scoped child expression. Instances are
 * immutable, thread-safe, and resource-free.</p>
 *
 * @param fieldName field identifier text
 * @param fieldNameSpan source span of the field identifier
 * @param colonSpan source span of the separating colon
 * @param expression scoped syntax child
 * @param sourceSpan source span of the full field scope expression
 */
public record FieldScopeExpression(
        String fieldName,
        SourceSpan fieldNameSpan,
        SourceSpan colonSpan,
        QueryExpression expression,
        SourceSpan sourceSpan) implements QueryExpression {

    /**
     * Creates a validated field-scope syntax expression.
     *
     * @throws NullPointerException if {@code fieldName}, {@code fieldNameSpan}, {@code colonSpan},
     *         {@code expression}, or {@code sourceSpan} is {@code null}
     * @throws IllegalArgumentException if {@code fieldName} is not an ASCII field identifier
     */
    public FieldScopeExpression {
        fieldName = Objects.requireNonNull(fieldName, "fieldName");
        fieldNameSpan = Objects.requireNonNull(fieldNameSpan, "fieldNameSpan");
        colonSpan = Objects.requireNonNull(colonSpan, "colonSpan");
        expression = Objects.requireNonNull(expression, "expression");
        sourceSpan = Objects.requireNonNull(sourceSpan, "sourceSpan");
        if (!AstValidation.isAsciiFieldIdentifier(fieldName)) {
            throw new IllegalArgumentException("fieldName must be an ASCII field identifier.");
        }
    }
}

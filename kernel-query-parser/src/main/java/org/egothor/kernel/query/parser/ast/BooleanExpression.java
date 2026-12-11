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

import java.util.List;
import java.util.Objects;

/**
 * Boolean syntax group containing operands joined by one operator.
 *
 * <p>Whitespace outside quotes and explicit {@code &&} produce {@link QueryBooleanOperator#AND}.
 * Explicit {@code ||} produces {@link QueryBooleanOperator#OR}. This node is not CNF, not an
 * optimizer result, and not a cursor plan. Instances are immutable, thread-safe, and resource-free;
 * the operand list is defensively copied and returned as an immutable list.</p>
 *
 * @param operator boolean operator represented by this group
 * @param operands immutable operand list; must contain at least two operands
 * @param sourceSpan source span of the group
 */
public record BooleanExpression(QueryBooleanOperator operator, List<QueryExpression> operands, SourceSpan sourceSpan)
        implements QueryExpression {

    /**
     * Creates a validated immutable boolean syntax group.
     *
     * @throws NullPointerException if {@code operator}, {@code operands}, {@code sourceSpan}, or
     *         any operand is {@code null}
     * @throws IllegalArgumentException if {@code operands} contains fewer than two expressions
     */
    public BooleanExpression {
        operator = Objects.requireNonNull(operator, "operator");
        Objects.requireNonNull(operands, "operands");
        for (int index = 0; index < operands.size(); index++) {
            Objects.requireNonNull(operands.get(index), "operands[" + index + "]");
        }
        if (operands.size() < 2) {
            throw new IllegalArgumentException("operands must contain at least two expressions.");
        }
        operands = List.copyOf(operands);
        sourceSpan = Objects.requireNonNull(sourceSpan, "sourceSpan");
    }
}

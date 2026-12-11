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
 * Bounded two-term ordered proximity syntax atom.
 *
 * <p>The operands are original query term text, and the distance is the parsed non-negative integer
 * parameter from {@code [left N right]}. Distance {@code 0} represents adjacent ordered proximity
 * with zero intervening positions. The parser does not analyze operands, bind fields, inspect
 * positions, or decide whether the operands later produce zero, one, or many analyzed terms.
 * Instances are immutable, thread-safe, and resource-free.</p>
 *
 * @param leftOperand original left operand text
 * @param leftOperandSpan source span of the left operand
 * @param distance non-negative ordered proximity distance parameter
 * @param distanceSpan source span of the distance parameter
 * @param rightOperand original right operand text
 * @param rightOperandSpan source span of the right operand
 * @param sourceSpan source span of the whole proximity expression
 */
public record ProximityAtom(
        String leftOperand,
        SourceSpan leftOperandSpan,
        int distance,
        SourceSpan distanceSpan,
        String rightOperand,
        SourceSpan rightOperandSpan,
        SourceSpan sourceSpan) implements QueryExpression {

    /**
     * Creates a validated proximity syntax atom.
     *
     * @throws NullPointerException if {@code leftOperand}, {@code leftOperandSpan},
     *         {@code distanceSpan}, {@code rightOperand}, {@code rightOperandSpan}, or
     *         {@code sourceSpan} is {@code null}
     * @throws IllegalArgumentException if either operand is empty or contains a non-alphanumeric
     *         Unicode code point, or if {@code distance} is negative
     */
    public ProximityAtom {
        leftOperand = Objects.requireNonNull(leftOperand, "leftOperand");
        leftOperandSpan = Objects.requireNonNull(leftOperandSpan, "leftOperandSpan");
        distanceSpan = Objects.requireNonNull(distanceSpan, "distanceSpan");
        rightOperand = Objects.requireNonNull(rightOperand, "rightOperand");
        rightOperandSpan = Objects.requireNonNull(rightOperandSpan, "rightOperandSpan");
        sourceSpan = Objects.requireNonNull(sourceSpan, "sourceSpan");
        if (!AstValidation.isUnicodeAlphanumericRun(leftOperand)) {
            throw new IllegalArgumentException("leftOperand must contain only Unicode letters or digits.");
        }
        if (distance < 0) {
            throw new IllegalArgumentException("distance must be zero or positive: " + distance);
        }
        if (!AstValidation.isUnicodeAlphanumericRun(rightOperand)) {
            throw new IllegalArgumentException("rightOperand must contain only Unicode letters or digits.");
        }
    }
}

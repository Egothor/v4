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
 * Valid trailing-wildcard prefix syntax atom.
 *
 * <p>The parser creates this node only for unambiguous {@code abc*} syntax. The prefix text is
 * original query text and is not analyzer-normalized. Field capability checks, local lexicon
 * requirements, and prefix expansion remain later binding/execution responsibilities. Instances are
 * immutable, thread-safe, and resource-free.</p>
 *
 * @param prefix original prefix text before the trailing {@code *}
 * @param tokenText original full token text including the trailing {@code *}
 * @param sourceSpan source span of the full token
 * @param wildcardSpan source span of the trailing {@code *}
 */
public record PrefixAtom(String prefix, String tokenText, SourceSpan sourceSpan, SourceSpan wildcardSpan)
        implements QueryExpression {

    /**
     * Creates a validated prefix syntax atom.
     *
     * @throws NullPointerException if {@code prefix}, {@code tokenText}, {@code sourceSpan}, or
     *         {@code wildcardSpan} is {@code null}
     * @throws IllegalArgumentException if {@code prefix} is empty, contains a non-alphanumeric
     *         Unicode code point, or {@code tokenText} is not exactly {@code prefix + "*"}
     */
    public PrefixAtom {
        prefix = Objects.requireNonNull(prefix, "prefix");
        tokenText = Objects.requireNonNull(tokenText, "tokenText");
        sourceSpan = Objects.requireNonNull(sourceSpan, "sourceSpan");
        wildcardSpan = Objects.requireNonNull(wildcardSpan, "wildcardSpan");
        if (!AstValidation.isUnicodeAlphanumericRun(prefix)) {
            throw new IllegalArgumentException("prefix must contain only Unicode letters or digits.");
        }
        if (!tokenText.equals(prefix + "*")) {
            throw new IllegalArgumentException("tokenText must be the prefix followed by one trailing wildcard marker.");
        }
    }
}

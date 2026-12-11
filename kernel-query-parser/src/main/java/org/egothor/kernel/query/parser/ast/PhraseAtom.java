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
 * Quoted phrase syntax atom.
 *
 * <p>The phrase text is the original text between quote characters. A phrase with one token remains
 * a phrase node. The parser does not analyze phrase text, expand terms, apply stopword policy,
 * verify positions, or rewrite the phrase to an exact term. Instances are immutable, thread-safe,
 * and resource-free.</p>
 *
 * @param text original phrase text between quotes
 * @param sourceSpan source span including both quote characters
 * @param contentSpan source span of the text between quotes
 */
public record PhraseAtom(String text, SourceSpan sourceSpan, SourceSpan contentSpan) implements QueryExpression {

    /**
     * Creates a validated phrase syntax atom.
     *
     * @throws NullPointerException if {@code text}, {@code sourceSpan}, or {@code contentSpan} is
     *         {@code null}
     */
    public PhraseAtom {
        text = Objects.requireNonNull(text, "text");
        sourceSpan = Objects.requireNonNull(sourceSpan, "sourceSpan");
        contentSpan = Objects.requireNonNull(contentSpan, "contentSpan");
    }
}

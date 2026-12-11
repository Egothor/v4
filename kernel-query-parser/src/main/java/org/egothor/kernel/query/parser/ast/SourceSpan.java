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

/**
 * Half-open source span in Java {@code String} character offsets.
 *
 * <p>The parser reports offsets in UTF-16 {@code char} units, matching ordinary
 * {@link String#charAt(int)} indexing and substring boundaries. The end offset is exclusive.
 * Instances are immutable, thread-safe, and resource-free.</p>
 *
 * @param startOffset inclusive start offset; must be non-negative
 * @param endOffset exclusive end offset; must be greater than or equal to {@code startOffset}
 */
public record SourceSpan(int startOffset, int endOffset) {

    /**
     * Creates a validated source span.
     *
     * @throws IllegalArgumentException if {@code startOffset} is negative or {@code endOffset} is
     *         less than {@code startOffset}
     */
    public SourceSpan {
        if (startOffset < 0) {
            throw new IllegalArgumentException("startOffset must be non-negative: " + startOffset);
        }
        if (endOffset < startOffset) {
            throw new IllegalArgumentException(
                    "endOffset must be greater than or equal to startOffset: " + endOffset);
        }
    }

    /**
     * Returns an empty span at the supplied offset.
     *
     * @param offset source offset; must be non-negative
     * @return empty source span
     * @throws IllegalArgumentException if {@code offset} is negative
     */
    public static SourceSpan emptyAt(final int offset) {
        return new SourceSpan(offset, offset);
    }

    /**
     * Returns the span length in Java {@code char} units.
     *
     * @return non-negative span length
     */
    public int length() {
        return this.endOffset - this.startOffset;
    }

    /**
     * Returns whether the span is empty.
     *
     * @return {@code true} when {@link #length()} is zero
     */
    public boolean isEmpty() {
        return this.startOffset == this.endOffset;
    }
}

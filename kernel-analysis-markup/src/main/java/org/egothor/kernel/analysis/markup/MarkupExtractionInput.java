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

package org.egothor.kernel.analysis.markup;

import java.util.Objects;

/**
 * Immutable descriptor for one markup source supplied to an extractor.
 *
 * <p>E2d intentionally models an already available source string rather than file I/O. Future
 * modules may add channel or path based inputs with explicit ownership and resource lifecycle.
 * The source label is diagnostic only and must not be used as analyzer identity.</p>
 *
 * @param sourceLabel safe diagnostic source label
 * @param sourceText source text to extract
 */
public record MarkupExtractionInput(
        String sourceLabel,
        String sourceText) {

    /**
     * Creates an input descriptor.
     *
     * @param sourceLabel safe diagnostic source label
     * @param sourceText source text to extract
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if the source label is blank or unsafe
     */
    public MarkupExtractionInput {
        sourceLabel = MarkupText.requireStableText(sourceLabel, "sourceLabel");
        sourceText = Objects.requireNonNull(sourceText, "sourceText");
    }

    /**
     * Returns the source length in UTF-8 bytes without materializing an encoded byte array.
     *
     * <p>Malformed surrogate code units are counted as the one-byte replacement emitted by the
     * JDK's UTF-8 encoder. Extractors should still apply their own malformed-input policy when
     * malformed source text is semantically relevant.</p>
     *
     * @return UTF-8 byte length
     */
    public long sourceUtf8ByteLength() {
        long byteLength = 0L;
        int index = 0;
        while (index < this.sourceText.length()) {
            final char current = this.sourceText.charAt(index);
            if (current <= 0x7f) {
                byteLength++;
            } else if (current <= 0x7ff) {
                byteLength += 2L;
            } else if (Character.isHighSurrogate(current)
                    && index + 1 < this.sourceText.length()
                    && Character.isLowSurrogate(this.sourceText.charAt(index + 1))) {
                byteLength += 4L;
                index++;
            } else if (Character.isSurrogate(current)) {
                byteLength++;
            } else {
                byteLength += 3L;
            }
            index++;
        }
        return byteLength;
    }
}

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

package org.egothor.kernel.analysis.internal;

/**
 * Resolved primitive options for the G2a plain-text tokenizer.
 *
 * <p>The record is created during analyzer plan compilation. Token loops read its primitive
 * accessors rather than descriptor maps.</p>
 *
 * @param maxTokenUtf8Bytes maximum emitted normalized token length in UTF-8 bytes
 * @param retainInternalApostrophe whether apostrophe characters are retained between letters
 * @param retainInternalHyphen whether hyphen and dash characters are retained between letters or
 *        digits
 * @param retainUnderscore whether underscore is treated as a token character
 */
public record PlainTextTokenizerOptions(
        int maxTokenUtf8Bytes,
        boolean retainInternalApostrophe,
        boolean retainInternalHyphen,
        boolean retainUnderscore) {

    /**
     * Creates validated tokenizer options.
     *
     * @throws IllegalArgumentException if {@code maxTokenUtf8Bytes} is not positive
     */
    public PlainTextTokenizerOptions {
        if (maxTokenUtf8Bytes <= 0) {
            throw new IllegalArgumentException("maxTokenUtf8Bytes must be positive: " + maxTokenUtf8Bytes);
        }
    }
}

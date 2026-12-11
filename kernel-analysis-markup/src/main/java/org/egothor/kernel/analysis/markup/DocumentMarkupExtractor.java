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

/**
 * Extracts selected text/value streams from one markup document source.
 *
 * <p>An extractor is a pre-tokenization component. It converts a bounded source document into
 * ordered field/value text streams that can later be passed to the analyzer tokenizer and filter
 * pipeline. It must not tokenize text into search terms, compute term hashes, compute
 * {@code AnalyzerId} values, own posting layout, execute queries, score results, or publish
 * persistent storage.</p>
 *
 * <p>Implementations are expected to be stateless and thread-safe unless their own documentation
 * states a stricter lifecycle. The input and profile objects are immutable. Returned documents must
 * not retain mutable caller-owned buffers or parser workspace state.</p>
 *
 * <p>Extraction choices that can affect emitted text bytes, field/value boundaries, zones, or token
 * positions are analyzer-identity relevant. Future indexing integration must fold those choices
 * into canonical analyzer descriptor identity before extracted text is indexed.</p>
 */
public interface DocumentMarkupExtractor {

    /**
     * Extracts selected field/value text streams from one markup document source.
     *
     * @param input immutable source input descriptor
     * @param profile immutable extraction profile
     * @return immutable extracted document
     * @throws NullPointerException if {@code input} or {@code profile} is {@code null}
     * @throws IllegalArgumentException if the input violates resource limits or the extractor cannot
     *         process the source under the selected malformed-input policy
     */
    ExtractedMarkupDocument extract(MarkupExtractionInput input, MarkupExtractionProfile profile);
}

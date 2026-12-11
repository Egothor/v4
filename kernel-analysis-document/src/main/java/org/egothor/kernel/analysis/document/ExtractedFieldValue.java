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

package org.egothor.kernel.analysis.document;

import java.util.Objects;

/**
 * One bounded field/value text stream produced by document-source extraction.
 *
 * <p>The value is ready for later analyzer-layer tokenization. It does not contain analyzer tokens,
 * term hashes, persistent posting evidence, parser workspaces, or dependency-specific parser
 * objects.</p>
 *
 * @param fieldName stable target field name or selector
 * @param valueKind kind of extracted value
 * @param text extracted text
 * @param truncated whether this value was truncated to configured limits
 */
public record ExtractedFieldValue(
        String fieldName,
        ExtractedValueKind valueKind,
        String text,
        boolean truncated) {

    /**
     * Creates an extracted field/value record.
     *
     * @param fieldName stable target field name or selector
     * @param valueKind value kind
     * @param text extracted text
     * @param truncated whether the value was truncated
     * @throws NullPointerException if {@code fieldName}, {@code valueKind}, or {@code text} is
     *         {@code null}
     * @throws IllegalArgumentException if the field name is blank or unsafe
     */
    public ExtractedFieldValue {
        fieldName = DocumentText.requireStableText(fieldName, "fieldName");
        valueKind = Objects.requireNonNull(valueKind, "valueKind");
        text = Objects.requireNonNull(text, "text");
    }
}

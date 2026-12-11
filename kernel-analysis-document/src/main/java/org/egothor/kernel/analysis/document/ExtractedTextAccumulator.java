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

import java.util.ArrayList;
import java.util.List;

final class ExtractedTextAccumulator {

    private static final String BODY_FIELD = "body";

    private final char[] text;
    private int length;
    private boolean truncated;
    private boolean lastWasWhitespace;

    ExtractedTextAccumulator(final ExtractionResourceLimits limits) {
        this.text = new char[maxOutputCharacters(limits)];
        this.lastWasWhitespace = true;
    }

    void appendText(final String value) {
        for (int index = 0; index < value.length(); index++) {
            appendCharacter(value.charAt(index));
        }
    }

    void appendCharacters(
            final char[] characters,
            final int offset,
            final int count) {
        for (int index = 0; index < count; index++) {
            appendCharacter(characters[offset + index]);
        }
    }

    void appendBoundary() {
        if (this.length > 0 && !this.lastWasWhitespace) {
            appendCharacter(' ');
        }
    }

    List<ExtractedFieldValue> values() {
        if (this.length == 0) {
            return List.of();
        }
        final ArrayList<ExtractedFieldValue> values = new ArrayList<>(1);
        values.add(new ExtractedFieldValue(
                BODY_FIELD,
                ExtractedValueKind.TEXT,
                new String(this.text, 0, this.length).strip(),
                this.truncated));
        return values;
    }

    boolean truncated() {
        return this.truncated;
    }

    private void appendCharacter(final char value) {
        final boolean whitespace = Character.isWhitespace(value);
        if (whitespace && this.lastWasWhitespace) {
            return;
        }
        if (this.length >= this.text.length) {
            this.truncated = true;
            return;
        }
        this.text[this.length] = whitespace ? ' ' : value;
        this.length++;
        this.lastWasWhitespace = whitespace;
    }

    private static int maxOutputCharacters(final ExtractionResourceLimits limits) {
        return Math.min(limits.maxExtractedCharacters(), limits.maxFieldValueCharacters());
    }
}

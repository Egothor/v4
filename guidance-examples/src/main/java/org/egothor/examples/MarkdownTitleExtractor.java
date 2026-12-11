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

package org.egothor.examples;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;

/**
 * Minimal ATX heading extractor for guidance-doc corpus loading.
 *
 * <p>This helper intentionally handles only the first heading line and does not implement
 * full Markdown parsing.</p>
 */
final class MarkdownTitleExtractor {

    private MarkdownTitleExtractor() {
    }

    /**
     * Returns the first ATX heading from a Markdown document, or {@code null} when absent.
     *
     * <p>The extraction supports standard ATX heading markers ({@code #}, {@code ##}, ...),
     * and returns the first heading token only. It intentionally ignores code blocks,
     * fenced sections, and parser-specific constructs.</p>
     *
     * @param markdown full markdown text.
     * @return first heading text, or {@code null} if no heading is present.
     * @throws IOException unexpected reading failure while scanning the text.
     */
    static String extractFirstAtxHeading(final String markdown) throws IOException {
        if (markdown == null) {
            return null;
        }
        try (BufferedReader reader = new BufferedReader(new StringReader(markdown))) {
            String line;
            while (true) {
                line = reader.readLine();
                if (line == null) {
                    break;
                }
                final String extracted = extractHeadingFromLine(line);
                if (extracted != null) {
                    return extracted;
                }
            }
        }
        return null;
    }

    private static String extractHeadingFromLine(final String line) {
        if (line == null) {
            return null;
        }
        final String trimmed = line.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.charAt(0) != '#') {
            return null;
        }
        int index = 0;
        while (index < trimmed.length() && trimmed.charAt(index) == '#') {
            index++;
        }
        if (index == trimmed.length()) {
            return null;
        }
        if (!Character.isWhitespace(trimmed.charAt(index))) {
            return null;
        }
        final String heading = trimmed.substring(index).trim();
        return heading.isBlank() ? null : heading;
    }
}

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

package org.egothor.kernel.api.analysis;

import java.util.Locale;
import java.util.Objects;

/**
 * Identifies the language policy used by analyzer descriptors.
 *
 * <p>The value is a stable, normalized language tag used for descriptor compatibility and identity
 * derivation. It is not resolved through the default JVM locale, the host operating system, or any
 * process-global language registry. Instances are immutable and thread-safe, perform no I/O, and
 * own no language resource. Construction validates ASCII language-tag syntax and normalizes with
 * {@link Locale#ROOT} to avoid locale-sensitive behavior.</p>
 *
 * @param tag normalized lower-case language tag; {@code und} represents an undefined or
 *        language-neutral policy
 */
public record AnalyzerLanguage(String tag) {

    private static final int MAX_LANGUAGE_TAG_UTF8_BYTES = 35;

    /**
     * Language-neutral policy used when a tokenizer or filter does not depend on a language.
     */
    public static final AnalyzerLanguage UNDEFINED = new AnalyzerLanguage("und");

    /**
     * English language policy.
     */
    public static final AnalyzerLanguage ENGLISH = new AnalyzerLanguage("en");

    /**
     * Czech language policy.
     */
    public static final AnalyzerLanguage CZECH = new AnalyzerLanguage("cs");

    /**
     * Creates a normalized analyzer language.
     *
     * @param tag language tag to normalize; {@code und} represents an undefined or
     *        language-neutral policy
     * @throws NullPointerException if {@code tag} is {@code null}
     * @throws IllegalArgumentException if {@code tag} is blank or contains characters outside
     *         {@code A-Z}, {@code a-z}, {@code 0-9}, and {@code -}
     */
    public AnalyzerLanguage {
        Objects.requireNonNull(tag, "tag");
        if (tag.isBlank()) {
            throw new IllegalArgumentException("tag must not be blank.");
        }
        FormatTokenizerDescriptor.requireStableText(tag, "tag", MAX_LANGUAGE_TAG_UTF8_BYTES);
        for (int index = 0; index < tag.length(); index++) {
            final char character = tag.charAt(index);
            final boolean letter = character >= 'A' && character <= 'Z'
                    || character >= 'a' && character <= 'z';
            final boolean digit = character >= '0' && character <= '9';
            if (!letter && !digit && character != '-') {
                throw new IllegalArgumentException(
                        "tag must contain only ASCII letters, digits, or hyphen characters.");
            }
        }
        tag = tag.toLowerCase(Locale.ROOT);
    }

    /**
     * Returns whether this language represents a language-neutral descriptor component.
     *
     * <p>This is a constant-time comparison against the normalized {@code und} tag.</p>
     *
     * @return {@code true} when this language is {@code und}; otherwise {@code false}
     */
    public boolean isUndefined() {
        return "und".equals(tag);
    }
}

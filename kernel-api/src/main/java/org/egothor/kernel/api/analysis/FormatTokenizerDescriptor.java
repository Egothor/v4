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

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable descriptor for the first stage of an analyzer pipeline.
 *
 * <p>A tokenizer descriptor identifies a format-specific tokenizer and the stable options that
 * influence emitted lexical tokens. The descriptor is a control-plane object. Runtime analyzer
 * implementations should resolve it into execution state before processing input and must not
 * perform registry lookup or descriptor traversal for each emitted token.</p>
 *
 * <p>Instances are immutable and thread-safe. Option maps are defensively copied and are encoded in
 * sorted key order when an analyzer identity is derived, so caller map iteration order does not
 * affect identity. The descriptor owns no tokenizer implementation, input stream, file handle,
 * memory mapping, or external extension resource. Memory use is proportional to the number and
 * length of option keys and values.</p>
 *
 * @param kind built-in tokenizer kind or {@link FormatTokenizerKind#EXTERNAL}
 * @param extensionKind stable extension kind identifier when {@code kind} is {@code EXTERNAL};
 *        otherwise an empty string
 * @param version stable tokenizer behavior version
 * @param options immutable tokenizer options that affect token output
 */
public record FormatTokenizerDescriptor(
        FormatTokenizerKind kind,
        String extensionKind,
        String version,
        Map<String, String> options) {

    static final int MAX_TEXT_UTF8_BYTES = 1_024;
    static final int MAX_OPTION_KEY_UTF8_BYTES = 128;
    static final int MAX_OPTION_VALUE_UTF8_BYTES = 1_024;
    static final int MAX_OPTION_COUNT = 64;

    /**
     * Creates a validated tokenizer descriptor.
     *
     * @throws NullPointerException if {@code kind}, {@code extensionKind}, {@code version}, or
     *         {@code options} is {@code null}, or if an option key or value is {@code null}
     * @throws IllegalArgumentException if required text fields are blank, if an external descriptor
     *         lacks an extension kind, or if a built-in descriptor supplies one
     */
    public FormatTokenizerDescriptor {
        kind = Objects.requireNonNull(kind, "kind");
        extensionKind = Objects.requireNonNull(extensionKind, "extensionKind");
        version = requireStableText(version, "version", MAX_TEXT_UTF8_BYTES);
        Objects.requireNonNull(options, "options");
        if (kind == FormatTokenizerKind.EXTERNAL) {
            extensionKind = requireStableText(extensionKind, "extensionKind", MAX_TEXT_UTF8_BYTES);
        } else if (!extensionKind.isEmpty()) {
            throw new IllegalArgumentException("extensionKind must be empty for built-in tokenizer kinds.");
        }
        validateOptions(options);
        options = Map.copyOf(options);
    }

    /**
     * Creates a plain-text tokenizer descriptor.
     *
     * <p>The supplied option map remains caller-owned and is copied by the returned descriptor.
     * This factory performs validation only; it does not instantiate tokenizer execution state or
     * perform I/O.</p>
     *
     * @param version stable tokenizer behavior version
     * @param options tokenizer options that affect token output
     * @return tokenizer descriptor for {@link FormatTokenizerKind#PLAIN_TEXT}
     * @throws NullPointerException if {@code version} or {@code options} is {@code null}
     * @throws IllegalArgumentException if {@code version} is blank or an option key or value is
     *         invalid
     */
    public static FormatTokenizerDescriptor plainText(
            final String version,
            final Map<String, String> options) {
        return new FormatTokenizerDescriptor(FormatTokenizerKind.PLAIN_TEXT, "", version, options);
    }

    /**
     * Creates an extension tokenizer descriptor.
     *
     * <p>Gamma G1 exposes the descriptor boundary but does not support external tokenizers in the
     * built-in validation profile. The supplied option map remains caller-owned and is copied by
     * the returned descriptor. This factory does not load extension code or perform registry
     * lookup.</p>
     *
     * @param extensionKind stable extension kind identifier
     * @param version stable tokenizer behavior version
     * @param options tokenizer options that affect token output
     * @return extension tokenizer descriptor
     * @throws NullPointerException if a parameter is {@code null}
     * @throws IllegalArgumentException if a text field is blank or an option key or value is invalid
     */
    public static FormatTokenizerDescriptor external(
            final String extensionKind,
            final String version,
            final Map<String, String> options) {
        return new FormatTokenizerDescriptor(
                FormatTokenizerKind.EXTERNAL,
                extensionKind,
                version,
                options);
    }

    private static void validateOptions(final Map<String, String> options) {
        if (options.size() > MAX_OPTION_COUNT) {
            throw new IllegalArgumentException("options must contain at most "
                    + MAX_OPTION_COUNT + " entries: " + options.size());
        }
        for (Map.Entry<String, String> entry : options.entrySet()) {
            requireStableText(entry.getKey(), "option key", MAX_OPTION_KEY_UTF8_BYTES);
            requireStableText(entry.getValue(), "option value", MAX_OPTION_VALUE_UTF8_BYTES);
        }
    }

    static String requireNonBlank(final String value, final String name) {
        return requireStableText(value, name, MAX_TEXT_UTF8_BYTES);
    }

    static String requireStableText(final String value, final String name, final int maxUtf8Bytes) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
        final int utf8Length = value.getBytes(StandardCharsets.UTF_8).length;
        if (utf8Length > maxUtf8Bytes) {
            throw new IllegalArgumentException(name + " must be at most "
                    + maxUtf8Bytes + " UTF-8 bytes: " + utf8Length);
        }
        for (int index = 0; index < value.length(); index++) {
            if (Character.isISOControl(value.charAt(index))) {
                throw new IllegalArgumentException(name + " must not contain control characters.");
            }
        }
        return value;
    }
}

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

package org.egothor.server.internal.search;

import java.time.Instant;
import java.util.Objects;

/**
 * Shared bounded validation helpers for T12 internal search DTOs.
 */
final class ServerSearchValidation {

    private ServerSearchValidation() {
        throw new AssertionError("No instances of ServerSearchValidation are allowed.");
    }

    static String requireText(final String value, final String name, final int maxLength) {
        Objects.requireNonNull(value, name);
        final String text = value.trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
        if (text.length() > maxLength) {
            throw new IllegalArgumentException(name + " exceeds the maximum length.");
        }
        int index = 0;
        while (index < text.length()) {
            final char current = text.charAt(index);
            if (Character.isHighSurrogate(current)) {
                if (index + 1 >= text.length() || !Character.isLowSurrogate(text.charAt(index + 1))) {
                    throw new IllegalArgumentException(name + " contains invalid Unicode scalar value.");
                }
                index += 2;
            } else if (Character.isLowSurrogate(current)) {
                throw new IllegalArgumentException(name + " contains invalid Unicode scalar value.");
            } else {
                if (Character.isISOControl(current)) {
                    throw new IllegalArgumentException(name + " must not contain control characters.");
                }
                index++;
            }
        }
        return text;
    }

    static String optionalText(final String value, final String name, final int maxLength) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return requireText(value, name, maxLength);
    }

    static String requireQueryString(final String value) {
        Objects.requireNonNull(value, "queryString");
        validateUnicodeScalars(value, "queryString", true);
        return value;
    }

    static String requireIndexId(final String value) {
        final String text = requireText(value, "indexId", 64);
        if (!text.startsWith("idx-")) {
            throw new IllegalArgumentException("indexId must use the idx- prefix.");
        }
        for (int index = 0; index < text.length(); index++) {
            final char character = text.charAt(index);
            final boolean lower = character >= 'a' && character <= 'z';
            final boolean digit = character >= '0' && character <= '9';
            if (!lower && !digit && character != '-') {
                throw new IllegalArgumentException("indexId contains unsupported identifier characters.");
            }
        }
        return text;
    }

    static String requireAuditTargetId(final String value) {
        final String text = requireText(value, "auditTargetId", 64);
        if (text.startsWith("idx-")) {
            return requireIndexId(text);
        }
        if (text.length() < 3 || text.charAt(0) < 'a' || text.charAt(0) > 'z') {
            throw new IllegalArgumentException("Audit target ID is invalid.");
        }
        for (int index = 1; index < text.length(); index++) {
            final char character = text.charAt(index);
            final boolean lower = character >= 'a' && character <= 'z';
            final boolean digit = character >= '0' && character <= '9';
            if (!lower && !digit && character != '-') {
                throw new IllegalArgumentException("Audit target ID contains unsupported characters.");
            }
        }
        return text;
    }

    static boolean queryUtf8WithinLimit(final String value, final int maxBytes) {
        return utf8WithinLimit(value, "queryString", maxBytes, true);
    }

    static String requireUtf8Text(final String value, final String name, final int maxBytes) {
        Objects.requireNonNull(value, name);
        final String text = value.trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
        if (!utf8WithinLimit(text, name, maxBytes, false)) {
            throw new IllegalArgumentException(name + " exceeds the maximum UTF-8 byte length.");
        }
        return text;
    }

    static Instant requireInstant(final Instant value) {
        return Objects.requireNonNull(value, "requestedAt");
    }

    private static void validateUnicodeScalars(
            final String value,
            final String name,
            final boolean allowQueryWhitespaceControls) {
        int index = 0;
        while (index < value.length()) {
            final char current = value.charAt(index);
            if (Character.isHighSurrogate(current)) {
                if (index + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(index + 1))) {
                    throw new IllegalArgumentException(name + " contains invalid Unicode scalar value.");
                }
                index += 2;
            } else if (Character.isLowSurrogate(current)) {
                throw new IllegalArgumentException(name + " contains invalid Unicode scalar value.");
            } else {
                if (Character.isISOControl(current)
                        && (!allowQueryWhitespaceControls || !isQueryWhitespaceControl(current))) {
                    throw new IllegalArgumentException(name + " must not contain control characters.");
                }
                index++;
            }
        }
    }

    private static boolean utf8WithinLimit(
            final String value,
            final String name,
            final int maxBytes,
            final boolean allowQueryWhitespaceControls) {
        if (maxBytes <= 0) {
            throw new IllegalArgumentException("maxBytes must be positive.");
        }
        int bytes = 0;
        int index = 0;
        while (index < value.length()) {
            final char current = value.charAt(index);
            final int codePoint;
            if (Character.isHighSurrogate(current)) {
                if (index + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(index + 1))) {
                    throw new IllegalArgumentException(name + " contains invalid Unicode scalar value.");
                }
                codePoint = Character.toCodePoint(current, value.charAt(index + 1));
                index += 2;
            } else if (Character.isLowSurrogate(current)) {
                throw new IllegalArgumentException(name + " contains invalid Unicode scalar value.");
            } else {
                if (Character.isISOControl(current)
                        && (!allowQueryWhitespaceControls || !isQueryWhitespaceControl(current))) {
                    throw new IllegalArgumentException(name + " must not contain control characters.");
                }
                codePoint = current;
                index++;
            }
            bytes += utf8ByteCount(codePoint);
            if (bytes > maxBytes) {
                return false;
            }
        }
        return true;
    }

    private static int utf8ByteCount(final int codePoint) {
        if (codePoint <= 0x7F) {
            return 1;
        }
        if (codePoint <= 0x7FF) {
            return 2;
        }
        if (codePoint <= 0xFFFF) {
            return 3;
        }
        return 4;
    }

    private static boolean isQueryWhitespaceControl(final char character) {
        return character == '\t' || character == '\n' || character == '\r';
    }
}

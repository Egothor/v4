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

package org.egothor.documentstore.internal.kappa;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;

/**
 * Bounded text validation for internal Kappa metadata, provenance, and projection descriptors.
 */
final class SafeText {

    static final int MAX_METADATA_KEY_BYTES = 128;
    static final int MAX_METADATA_VALUE_BYTES = 4_096;
    static final int MAX_PROVENANCE_VALUE_BYTES = 4_096;
    static final int MAX_PROJECTION_FIELD_BYTES = 1_048_576;
    static final int MAX_DIAGNOSTIC_BYTES = 512;
    static final int MAX_SELECTED_TOKEN_BYTES = 128;

    private static final String[] FORBIDDEN_SAFE_TEXT_MARKERS = {
            "barrelid",
            "localdocid",
            ".kpsg",
            "source-segment-",
            "catalog-page",
            "stack trace",
            "stacktrace",
            "exception:",
            "bearer ",
            "token=",
            "secret=",
            "/home/",
            "\\users\\",
            "c:\\",
            "../",
            "://"
    };

    private SafeText() {
        throw new AssertionError("No instances of SafeText are allowed.");
    }

    static String requireKey(final String value, final String fieldName) {
        final String text = requireBoundedText(value, fieldName, MAX_METADATA_KEY_BYTES);
        validateMachineKey(text, fieldName);
        return text;
    }

    static String requireSafeMetadataValue(final String value, final String fieldName) {
        final String text = requireBoundedText(value, fieldName, MAX_METADATA_VALUE_BYTES);
        rejectUnsafeMarkers(text, fieldName);
        return text;
    }

    static String requireExplicitlyAllowedValue(final String value, final String fieldName) {
        return requireBoundedText(value, fieldName, MAX_METADATA_VALUE_BYTES);
    }

    static String requireSafeProvenanceValue(final String value, final String fieldName) {
        final String text = requireBoundedText(value, fieldName, MAX_PROVENANCE_VALUE_BYTES);
        rejectUnsafeMarkers(text, fieldName);
        return text;
    }

    static String requireProjectionFieldValue(final String value, final String fieldName) {
        return requireBoundedText(value, fieldName, MAX_PROJECTION_FIELD_BYTES);
    }

    static String requireSelectedToken(final String value, final String fieldName) {
        final String text = requireBoundedText(value, fieldName, MAX_SELECTED_TOKEN_BYTES);
        rejectUnsafeMarkers(text, fieldName);
        if (containsHtmlDelimiter(text)) {
            throw new IllegalArgumentException(fieldName + " must not contain markup delimiters.");
        }
        return text;
    }

    static String requireSafeSnippetText(final String value, final String fieldName, final int maxBytes) {
        final String text = requireBoundedText(value, fieldName, maxBytes);
        rejectUnsafeMarkers(text, fieldName);
        return text;
    }

    static String requireSafeDiagnostic(final String value, final String fieldName) {
        final String text = requireBoundedText(value, fieldName, MAX_DIAGNOSTIC_BYTES);
        rejectUnsafeMarkers(text, fieldName);
        return text;
    }

    static boolean containsUnsafeMarker(final String value) {
        Objects.requireNonNull(value, "value");
        final String lower = value.toLowerCase(Locale.ROOT);
        for (final String marker : FORBIDDEN_SAFE_TEXT_MARKERS) {
            if (lower.contains(marker)) {
                return true;
            }
        }
        return false;
    }

    static String requireBoundedText(final String value, final String fieldName, final int maxBytes) {
        Objects.requireNonNull(value, fieldName);
        final String text = value.trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException(fieldName + " must not be blank.");
        }
        if (text.getBytes(StandardCharsets.UTF_8).length > maxBytes) {
            throw new IllegalArgumentException(fieldName + " exceeds the maximum UTF-8 byte length.");
        }
        for (int index = 0; index < text.length(); index++) {
            if (Character.isISOControl(text.charAt(index))) {
                throw new IllegalArgumentException(fieldName + " must not contain control characters.");
            }
        }
        return text;
    }

    private static void validateMachineKey(final String value, final String fieldName) {
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            final boolean lower = character >= 'a' && character <= 'z';
            final boolean digit = character >= '0' && character <= '9';
            if (!lower && !digit && character != '-' && character != '_' && character != '.') {
                throw new IllegalArgumentException(
                        fieldName + " may contain only lowercase letters, digits, hyphen, underscore, and dot.");
            }
        }
    }

    private static void rejectUnsafeMarkers(final String value, final String fieldName) {
        if (containsUnsafeMarker(value)) {
            throw new IllegalArgumentException(fieldName + " contains a marker forbidden in safe Kappa text.");
        }
    }

    private static boolean containsHtmlDelimiter(final String value) {
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            if (character == '<' || character == '>') {
                return true;
            }
        }
        return false;
    }
}

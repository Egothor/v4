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

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Objects;

/**
 * One bounded safe result-card display field.
 *
 * @param status closed disclosure status
 * @param value safe display value, present only when {@code status} is {@code AVAILABLE}
 */
record KappaResultCardField(KappaResultCardFieldStatus status, String value) {

    private static final int MAX_TITLE_BYTES = 512;
    private static final int MAX_URL_BYTES = 2_048;
    private static final int MAX_DISPLAY_URL_BYTES = 1_024;
    private static final int MAX_TIMESTAMP_BYTES = 64;
    private static final int MAX_TYPE_BYTES = 128;
    private static final int MAX_DESCRIPTION_BYTES = 2_048;

    KappaResultCardField {
        status = Objects.requireNonNull(status, "status");
        if (status == KappaResultCardFieldStatus.AVAILABLE) {
            requirePresentValue(value);
        } else if (value != null) {
            throw new IllegalArgumentException("Unavailable result-card fields must not carry display values.");
        }
    }

    static KappaResultCardField unavailable() {
        return new KappaResultCardField(KappaResultCardFieldStatus.UNAVAILABLE, null);
    }

    static KappaResultCardField redacted() {
        return new KappaResultCardField(KappaResultCardFieldStatus.REDACTED, null);
    }

    static KappaResultCardField malformedUnsafe() {
        return new KappaResultCardField(KappaResultCardFieldStatus.MALFORMED_UNSAFE, null);
    }

    static KappaResultCardField titleEvidence(final String value) {
        return safeTextEvidence(value, MAX_TITLE_BYTES, true);
    }

    static KappaResultCardField descriptionEvidence(final String value) {
        return safeTextEvidence(value, MAX_DESCRIPTION_BYTES, true);
    }

    static KappaResultCardField contentTypeEvidence(final String value) {
        return safeTextEvidence(value, MAX_TYPE_BYTES, false);
    }

    static KappaResultCardField sourceTypeEvidence(final String value) {
        return safeTextEvidence(value, MAX_TYPE_BYTES, false);
    }

    static KappaResultCardField storedAtEvidence(final String value) {
        final KappaResultCardField bounded = safeTextEvidence(value, MAX_TIMESTAMP_BYTES, false);
        if (bounded.status() != KappaResultCardFieldStatus.AVAILABLE) {
            return bounded;
        }
        try {
            Instant.parse(bounded.value());
        } catch (final DateTimeParseException exception) {
            return malformedUnsafe();
        }
        return bounded;
    }

    static KappaResultCardField urlEvidence(final String value) {
        if (!hasSafeTextShape(value, MAX_URL_BYTES, false, false)) {
            return malformedUnsafe();
        }
        final String trimmed = value.trim();
        final URI uri;
        try {
            uri = new URI(trimmed);
        } catch (final URISyntaxException exception) {
            return malformedUnsafe();
        }
        final String scheme = uri.getScheme();
        if (scheme == null) {
            return malformedUnsafe();
        }
        final String lowerScheme = scheme.toLowerCase(Locale.ROOT);
        if (!"http".equals(lowerScheme) && !"https".equals(lowerScheme)) {
            return malformedUnsafe();
        }
        if (uri.getUserInfo() != null || uri.getHost() == null || uri.getHost().isBlank()) {
            return malformedUnsafe();
        }
        if (containsSensitiveUrlMarker(trimmed)) {
            return malformedUnsafe();
        }
        return new KappaResultCardField(KappaResultCardFieldStatus.AVAILABLE, trimmed);
    }

    static KappaResultCardField displayUrlEvidence(final String value) {
        final KappaResultCardField url = urlEvidence(value);
        if (url.status() == KappaResultCardFieldStatus.AVAILABLE) {
            return url;
        }
        return safeTextEvidence(value, MAX_DISPLAY_URL_BYTES, false);
    }

    static KappaResultCardField snippetTextEvidence(final String value) {
        try {
            return new KappaResultCardField(
                    KappaResultCardFieldStatus.AVAILABLE,
                    SafeText.requireSafeSnippetText(
                            value,
                            "snippetText",
                            SnippetPolicy.DEFAULT_MAX_SNIPPET_CHARACTERS * 4));
        } catch (final IllegalArgumentException exception) {
            return malformedUnsafe();
        }
    }

    @Override
    public String toString() {
        return "KappaResultCardField[status="
                + status
                + ", hasValue="
                + (value != null)
                + ']';
    }

    private static KappaResultCardField safeTextEvidence(
            final String value,
            final int maxUtf8Bytes,
            final boolean rejectMarkupDelimiters) {
        if (!hasSafeTextShape(value, maxUtf8Bytes, rejectMarkupDelimiters)) {
            return malformedUnsafe();
        }
        return new KappaResultCardField(KappaResultCardFieldStatus.AVAILABLE, value.trim());
    }

    private static boolean hasSafeTextShape(
            final String value,
            final int maxUtf8Bytes,
            final boolean rejectMarkupDelimiters) {
        return hasSafeTextShape(value, maxUtf8Bytes, rejectMarkupDelimiters, true);
    }

    private static boolean hasSafeTextShape(
            final String value,
            final int maxUtf8Bytes,
            final boolean rejectMarkupDelimiters,
            final boolean rejectUnsafeMarkers) {
        if (value == null || value.isBlank()) {
            return false;
        }
        final String trimmed = value.trim();
        if (trimmed.getBytes(StandardCharsets.UTF_8).length > maxUtf8Bytes) {
            return false;
        }
        for (int index = 0; index < trimmed.length(); index++) {
            final char character = trimmed.charAt(index);
            if (Character.isISOControl(character)) {
                return false;
            }
            if (rejectMarkupDelimiters && (character == '<' || character == '>')) {
                return false;
            }
        }
        return !rejectUnsafeMarkers || !SafeText.containsUnsafeMarker(trimmed);
    }

    private static boolean containsSensitiveUrlMarker(final String value) {
        final String lower = value.toLowerCase(Locale.ROOT);
        return lower.contains("bearer ")
                || lower.contains("token=")
                || lower.contains("secret=")
                || lower.contains("authorization")
                || lower.contains("cookie");
    }

    private static void requirePresentValue(final String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Available result-card fields require a display value.");
        }
    }
}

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

package org.egothor.server.internal.audit;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;

/**
 * Shared bounds and validation helpers for the internal audit subsystem.
 */
final class AuditValidation {

    static final int EVENT_VERSION = 1;
    static final int MAX_REFERENCE_LENGTH = 160;
    static final int MAX_REQUEST_ID_LENGTH = 96;
    static final int MAX_PAYLOAD_FIELDS = 48;
    static final int MAX_PAYLOAD_VALUE_LENGTH = 512;
    static final int MAX_ARRAY_LENGTH = 64;
    static final int MAX_EVENT_BYTES = 16 * 1024;
    static final int MAX_LINE_BYTES = 32 * 1024;
    static final long MIN_SEGMENT_BYTES = 512L;
    static final long MAX_SEGMENT_BYTES = 32L * 1024L * 1024L;
    static final long MAX_VERIFICATION_SEGMENT_BYTES = MAX_SEGMENT_BYTES;
    static final long MAX_VERIFICATION_EVENTS = 65_536L;
    static final Duration MIN_SEGMENT_AGE = Duration.ofSeconds(1L);
    static final Duration MAX_SEGMENT_AGE = Duration.ofDays(30L);
    static final String GENESIS_HASH =
            "0000000000000000000000000000000000000000000000000000000000000000";

    private AuditValidation() {
    }

    static String validateReference(final String value, final String fieldName) {
        return validateText(value, fieldName, MAX_REFERENCE_LENGTH, false);
    }

    static String validateOptionalReference(final String value, final String fieldName) {
        if (value == null) {
            return null;
        }
        return validateReference(value, fieldName);
    }

    static String validateRequestId(final String value, final String fieldName) {
        return validateText(value, fieldName, MAX_REQUEST_ID_LENGTH, false);
    }

    static String validatePayloadValue(final String value, final String fieldName) {
        return validateText(value, fieldName, MAX_PAYLOAD_VALUE_LENGTH, true);
    }

    static String validateText(
            final String value,
            final String fieldName,
            final int maxLength,
            final boolean allowSpaces) {
        if (value == null) {
            throw new AuditException(fieldName + " is required.");
        }
        if (value.isBlank()) {
            throw new AuditException(fieldName + " must not be blank.");
        }
        if (value.length() > maxLength) {
            throw new AuditException(fieldName + " exceeds the maximum supported length.");
        }
        validateUnicodeScalars(value, fieldName);
        int index = 0;
        while (index < value.length()) {
            final int codePoint = value.codePointAt(index);
            if (Character.isISOControl(codePoint)) {
                throw new AuditException(fieldName + " contains an unsupported control character.");
            }
            if (!allowSpaces && Character.isWhitespace(codePoint)) {
                throw new AuditException(fieldName + " contains unsupported whitespace.");
            }
            index += Character.charCount(codePoint);
        }
        return value;
    }

    static void validateUnicodeScalars(final String value, final String fieldName) {
        if (value == null) {
            throw new AuditException(fieldName + " is required.");
        }
        int index = 0;
        while (index < value.length()) {
            final char character = value.charAt(index);
            if (Character.isHighSurrogate(character)) {
                if (index + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(index + 1))) {
                    throw new AuditException(fieldName + " contains an invalid Unicode scalar value.");
                }
                index += 2;
            } else if (Character.isLowSurrogate(character)) {
                throw new AuditException(fieldName + " contains an invalid Unicode scalar value.");
            } else {
                index++;
            }
        }
    }

    static byte[] encodeUtf8Strict(final String value, final String fieldName) {
        validateUnicodeScalars(value, fieldName);
        try {
            final ByteBuffer encoded = StandardCharsets.UTF_8.newEncoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .encode(CharBuffer.wrap(value));
            final byte[] bytes = new byte[encoded.remaining()];
            encoded.get(bytes);
            return bytes;
        } catch (final CharacterCodingException exception) {
            throw new AuditException(fieldName + " contains text that cannot be encoded as UTF-8.", exception);
        }
    }

    static Instant validateInstant(final Instant instant, final String fieldName) {
        if (instant == null) {
            throw new AuditException(fieldName + " is required.");
        }
        return instant;
    }

    static long validatePositiveLong(final long value, final String fieldName) {
        if (value <= 0L) {
            throw new AuditException(fieldName + " must be positive.");
        }
        return value;
    }

    static Duration validateSegmentAge(final Duration value) {
        if (value == null || value.compareTo(MIN_SEGMENT_AGE) < 0 || value.compareTo(MAX_SEGMENT_AGE) > 0) {
            throw new AuditException("Audit segment age is outside the supported range.");
        }
        return value;
    }

    static long validateSegmentBytes(final long value) {
        if (value < MIN_SEGMENT_BYTES || value > MAX_SEGMENT_BYTES) {
            throw new AuditException("Audit segment byte limit is outside the supported range.");
        }
        return value;
    }

    static Map<String, String> validatePayload(final Map<String, String> payload) {
        if (payload == null) {
            throw new AuditException("payload is required.");
        }
        if (payload.size() > MAX_PAYLOAD_FIELDS) {
            throw new AuditException("payload exceeds the maximum field count.");
        }
        for (final Map.Entry<String, String> entry : payload.entrySet()) {
            validateReference(entry.getKey(), "payload field");
            validatePayloadValue(entry.getValue(), "payload value");
        }
        return Map.copyOf(payload);
    }

    static <T> Collection<T> validateArray(final Collection<T> values, final String fieldName) {
        if (values == null) {
            throw new AuditException(fieldName + " is required.");
        }
        if (values.size() > MAX_ARRAY_LENGTH) {
            throw new AuditException(fieldName + " exceeds the maximum supported length.");
        }
        return values;
    }

    static String lower(final Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
